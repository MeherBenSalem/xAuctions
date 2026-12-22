package io.nightbeam.studio.xauctions;

import io.nightbeam.studio.xauctions.api.economy.EconomyProvider;
import io.nightbeam.studio.xauctions.api.model.*;
import io.nightbeam.studio.xauctions.api.storage.StorageProvider;
import io.nightbeam.studio.xauctions.internal.service.impl.AuctionServiceImpl;
import io.nightbeam.studio.xauctions.storage.json.JsonStorageProvider;
import io.nightbeam.studio.xauctions.utils.Log;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuctionFlowTest {
    @TempDir Path dir;
    final XAuctionsPlugin plugin = mock(XAuctionsPlugin.class, RETURNS_DEEP_STUBS);
    final Player player = mock(Player.class);
    final PlayerInventory inventory = mock(PlayerInventory.class);
    final EconomyProvider eco = mock(EconomyProvider.class);
    final BlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
    final UUID seller = UUID.randomUUID();
    final Auction listing = Auction.builder().auctionId(UUID.randomUUID()).sellerUuid(seller)
            .currency("vault").price(10).expireTime(Long.MAX_VALUE).build();
    AuctionServiceImpl service;
    org.mockito.MockedStatic<Bukkit> bukkit;
    org.mockito.MockedStatic<Log> log;

    @BeforeEach void setup() throws Exception {
        bukkit = mockStatic(Bukkit.class);
        log = mockStatic(Log.class);
        bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getInventory()).thenReturn(inventory);
        when(plugin.getEconomyManager().getProvider("vault")).thenReturn(eco);
        when(eco.has(any(), anyDouble())).thenReturn(true);
        when(plugin.getServer().getPlayer(seller)).thenReturn(null);
        when(plugin.getDataFolder()).thenReturn(dir.toFile());
        Files.createDirectories(dir.resolve("data"));
        var adapter = plugin.getPlatformAdapter();
        doAnswer(i -> tasks.add(i.getArgument(1))).when(adapter)
                .runEntityTask(any(), any());
        service = new AuctionServiceImpl(plugin);
    }

    @AfterEach void close() {
        if (bukkit != null) bukkit.close();
        if (log != null) log.close();
    }

    void drain(CompletableFuture<?> future) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!future.isDone() && System.nanoTime() < end) {
            Runnable task = tasks.poll(20, TimeUnit.MILLISECONDS);
            if (task != null) task.run();
        }
        future.get(1, TimeUnit.SECONDS);
    }

    AuctionRequest setupSale() {
        StorageProvider store = mock(StorageProvider.class);
        when(plugin.getStorageProvider()).thenReturn(store);
        when(store.loadPlayerAuctions(any())).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(store.saveAuction(any())).thenReturn(CompletableFuture.completedFuture(null));
        when(plugin.getListingLimitManager().canCreateListing(player, 0)).thenReturn(true);
        ItemStack stack = mock(ItemStack.class);
        when(stack.clone()).thenReturn(stack);
        when(stack.getAmount()).thenReturn(1);
        when(stack.isSimilar(stack)).thenReturn(true);
        when(inventory.getItemInMainHand()).thenReturn(stack);
        return new AuctionRequest(player, stack, 10, 60);
    }

    @Test void switchedSlotAbortsBeforeSave() throws Exception {
        AuctionRequest request = setupSale();
        when(inventory.getHeldItemSlot()).thenReturn(0, 1);
        var sale = service.createAuction(request);
        drain(sale);
        assertFalse(sale.join().isSuccess());
        verify(plugin.getStorageProvider(), never()).saveAuction(any());
        verify(inventory, never()).setItemInMainHand(any());
    }

    @Test void partialStackOnlyConsumesRequestedQuantity() throws Exception {
        var request = setupSale();
        ItemStack held = mock(ItemStack.class);
        ItemStack remainder = mock(ItemStack.class);
        when(inventory.getItemInMainHand()).thenReturn(held);
        when(held.isSimilar(request.item())).thenReturn(true);
        when(held.getAmount()).thenReturn(5);
        when(held.clone()).thenReturn(remainder);
        var sale = service.createAuction(request);
        drain(sale);
        assertTrue(sale.join().isSuccess());
        verify(remainder).setAmount(4);
        verify(inventory).setItemInMainHand(remainder);
    }

    @Test void overlappingSellsOnlySaveOneStack() throws Exception {
        AuctionRequest request = setupSale();
        var store = plugin.getStorageProvider();
        var first = service.createAuction(request);
        var second = service.createAuction(request);
        drain(CompletableFuture.allOf(first, second));
        assertTrue(first.join().isSuccess());
        assertFalse(second.join().isSuccess());
        verify(store).saveAuction(any());
        verify(inventory).setItemInMainHand(null);
        verify(player).saveData();
    }

    JsonStorageProvider seed() {
        var store = new JsonStorageProvider(plugin);
        when(plugin.getStorageProvider()).thenReturn(store);
        store.saveAuction(listing).join();
        return store;
    }

    @Test void fullInventoryReleasesBeforeDebit() throws Exception {
        var store = seed();
        when(inventory.firstEmpty()).thenReturn(-1);
        var buy = service.buyAuction(player, listing);
        drain(buy);
        assertFalse(buy.join().isSuccess());
        verify(eco, never()).withdraw(any(), anyDouble());
        assertEquals(1, store.loadActiveAuctions().join().size());
    }

    @Test void rejectedDebitReopensListing() throws Exception {
        var store = seed();
        var buy = service.buyAuction(player, listing);
        drain(buy);
        assertFalse(buy.join().isSuccess());
        verify(eco).withdraw(player, 10);
        assertEquals(1, store.loadActiveAuctions().join().size());
        assertNull(listing.getBuyerUuid());
        verify(inventory, never()).addItem(any(ItemStack[].class));
    }

    @Test void twoBuyersOnlyOneDebitAndDelivery() throws Exception {
        var store = seed();
        Player other = mock(Player.class);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        when(other.isOnline()).thenReturn(true);
        when(other.getInventory()).thenReturn(inventory);
        when(eco.withdraw(any(), eq(10.0))).thenReturn(true);
        ItemStack item = mock(ItemStack.class);
        Auction view = spy(listing);
        doReturn(item).when(view).getItemStack();
        var first = service.buyAuction(player, view);
        var second = service.buyAuction(other, view);
        drain(CompletableFuture.allOf(first, second));
        assertNotEquals(first.join().isSuccess(), second.join().isSuccess());
        verify(eco).withdraw(any(), eq(10.0));
        verify(inventory).addItem(item);
        verify(first.join().isSuccess() ? player : other).saveData();
        assertTrue(store.loadPlayerAuctions(seller).join().get(0).isSold());
    }

    JsonStorageProvider restart() {
        var reopened = new JsonStorageProvider(plugin);
        reopened.invalidateCache(listing.getAuctionId());
        return reopened;
    }

    @Test void restartBeforeDebitKeepsUnpaidListingOutOfBothViews() throws Exception {
        seed();
        service.buyAuction(player, listing);
        Objects.requireNonNull(tasks.poll(5, TimeUnit.SECONDS)).run();
        assertNotNull(tasks.poll(5, TimeUnit.SECONDS)); // stop before buyer task
        verify(eco, never()).withdraw(any(), anyDouble());
        checkHold(restart());
    }

    @Test void unknownDebitSurvivesRestartWithoutRetry() throws Exception {
        seed();
        when(eco.withdraw(player, 10)).thenThrow(new IllegalStateException("Lost response"));
        var buy = service.buyAuction(player, listing);
        drain(buy);
        assertFalse(buy.join().isSuccess());
        verify(eco).withdraw(player, 10);
        verify(inventory, never()).addItem(any(ItemStack[].class));
        checkHold(restart());
    }

    @Test void interruptionAfterDebitDoesNotReopenOrPaySeller() throws Exception {
        seed();
        when(eco.withdraw(player, 10)).thenReturn(true);
        doThrow(new IllegalStateException("Save failed")).when(player).saveData();
        var buy = service.buyAuction(player, listing);
        drain(buy);
        assertFalse(buy.join().isSuccess());
        verify(eco).withdraw(player, 10);
        verify(eco, never()).deposit(any(), anyDouble());
        checkHold(restart());
    }

    void checkHold(StorageProvider store) {
        UUID id = listing.getAuctionId();
        assertTrue(store.loadActiveAuctions().join().isEmpty());
        assertTrue(store.loadPlayerAuctions(seller).join().isEmpty());
        assertFalse(store.reserveBuy(id, UUID.randomUUID()).join());
        assertFalse(store.finishBuy(id, UUID.randomUUID(), false).join());
        assertTrue(store.finishBuy(id, player.getUniqueId(), false).join());
        assertEquals(1, store.loadActiveAuctions().join().size());
    }
}
