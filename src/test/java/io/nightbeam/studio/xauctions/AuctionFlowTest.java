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

    @Test void overlappingSellsOnlySaveOneStack() throws Exception {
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
        AuctionRequest request = new AuctionRequest(player, stack, 10, 60);
        var first = service.createAuction(request);
        var second = service.createAuction(request);
        drain(CompletableFuture.allOf(first, second));
        assertTrue(first.join().isSuccess());
        assertFalse(second.join().isSuccess());
        verify(store).saveAuction(any());
        verify(inventory).setItemInMainHand(null);
    }

    JsonStorageProvider seed() {
        var store = new JsonStorageProvider(plugin);
        when(plugin.getStorageProvider()).thenReturn(store);
        store.saveAuction(listing).join();
        return store;
    }

    @Test void rejectedDebitReopensListing() throws Exception {
        var store = seed();
        var buy = service.buyAuction(player, listing);
        drain(buy);
        assertFalse(buy.join().isSuccess());
        verify(eco).withdraw(player, 10);
        assertEquals(1, store.loadActiveAuctions().join().size());
        assertNull(listing.getBuyerUuid());
        verifyNoInteractions(inventory);
    }
}
