package io.nightbeam.studio.xauctions.storage.json;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import io.nightbeam.studio.xauctions.api.model.Auction;
import io.nightbeam.studio.xauctions.api.storage.StorageProvider;
import io.nightbeam.studio.xauctions.XAuctionsPlugin;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public class JsonStorageProvider implements StorageProvider {

    private final XAuctionsPlugin plugin;
    private final Gson gson;
    private final File auctionsFile;
    private final File backupDir;

    // In-memory cache for fast access, synced to file periodically or on change
    private final Map<UUID, Auction> auctionCache = new ConcurrentHashMap<>();

    public JsonStorageProvider(XAuctionsPlugin plugin) {
        this.plugin = plugin;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .registerTypeHierarchyAdapter(org.bukkit.inventory.ItemStack.class,
                        new io.nightbeam.studio.xauctions.utils.ItemStackGsonAdapter())
                .create();
        this.auctionsFile = new File(plugin.getDataFolder(), "data/auctions.json");
        this.backupDir = new File(plugin.getDataFolder(), "backups");
    }

    @Override
    public void init() {
        if (!auctionsFile.getParentFile().exists()) {
            auctionsFile.getParentFile().mkdirs();
        }
        if (!backupDir.exists()) {
            backupDir.mkdirs();
        }

        // Initial load
        loadFromFile();

        // Start auto-backup task
        // Start auto-backup task
        io.nightbeam.studio.xauctions.utils.SchedulerUtils.runTimerAsync(plugin, this::createBackup, 6000L, 6000L); // Every
                                                                                                                    // 5
                                                                                                                    // mins
    }

    @Override
    public void shutdown() {
        persist(auctionCache);
    }

    private synchronized void loadFromFile() {
        if (!auctionsFile.exists())
            return;

        try (Reader reader = new FileReader(auctionsFile)) {
            List<Auction> list = gson.fromJson(reader, new TypeToken<List<Auction>>() {
            }.getType());
            if (list != null) {
                list.forEach(a -> auctionCache.put(a.getAuctionId(), a));
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load auctions.json", e);
        }
    }

    private synchronized void persist(Map<UUID, Auction> next) {
        var target = auctionsFile.toPath();
        var temp = target.resolveSibling("auctions.json.tmp");
        try {
            try (Writer writer = new FileWriter(temp.toFile())) {
                gson.toJson(new ArrayList<>(next.values()), writer);
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Publish only after a complete replacement. GUI callers never mutate the live cache.
    private synchronized void replace(UUID id, Auction value) {
        var next = new HashMap<>(auctionCache);
        if (value == null) next.remove(id);
        else next.put(id, value);
        persist(next);
        if (value == null) auctionCache.remove(id);
        else auctionCache.put(id, value);
    }

    private void createBackup() {
        if (!auctionsFile.exists())
            return;
        try {
            String timestamp = String.valueOf(System.currentTimeMillis());
            File backup = new File(backupDir, "auctions_" + timestamp + ".json");
            Files.copy(auctionsFile.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);

            // Cleanup old backups (keep last 10)
            File[] files = backupDir.listFiles();
            if (files != null && files.length > 10) {
                Arrays.sort(files, Comparator.comparingLong(File::lastModified));
                for (int i = 0; i < files.length - 10; i++) {
                    files[i].delete();
                }
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to create JSON backup: " + e.getMessage());
        }
    }

    @Override
    public CompletableFuture<Void> saveAuction(Auction auction) {
        return CompletableFuture.runAsync(() -> {
            synchronized (this) {
                if (auctionCache.containsKey(auction.getAuctionId())) throw new IllegalStateException("Duplicate ID");
                replace(auction.getAuctionId(), auction.snapshot());
            }
        });
    }

    @Override
    public CompletableFuture<Void> updateAuction(Auction auction) {
        return CompletableFuture.runAsync(() -> {
            synchronized (this) {
                Auction current = auctionCache.get(auction.getAuctionId());
                if (current == null || current.isReserved() || current.isCollected()
                        || current.isSold() != auction.isSold())
                    throw new IllegalStateException("Listing changed");
                replace(auction.getAuctionId(), auction.snapshot());
            }
        });
    }

    @Override
    public CompletableFuture<Void> deleteAuction(UUID auctionId) {
        return CompletableFuture.runAsync(() -> {
            synchronized (this) {
                Auction current = auctionCache.get(auctionId);
                if (current != null && current.isReserved()) throw new IllegalStateException("Payment pending");
                replace(auctionId, null);
            }
        });
    }

    @Override
    public CompletableFuture<List<Auction>> loadActiveAuctions() {
        return CompletableFuture.supplyAsync(() -> auctionCache.values().stream()
                .filter(a -> !a.isReserved() && !a.isCollected() && !a.isSold() && !a.isDeleted() && !a.isExpired())
                .map(Auction::snapshot).toList());
    }

    @Override
    public CompletableFuture<List<Auction>> loadPlayerAuctions(UUID sellerUuid) {
        return CompletableFuture.supplyAsync(() -> auctionCache.values().stream()
                .filter(a -> !a.isReserved() && a.getSellerUuid().equals(sellerUuid))
                .map(Auction::snapshot).toList());
    }

    @Override
    public synchronized void invalidateCache(UUID auctionId) {
        loadFromFile();
    }

    @Override
    public CompletableFuture<Boolean> reserveBuy(UUID id, UUID buyer) {
        return CompletableFuture.supplyAsync(() -> {
            synchronized (this) {
                Auction current = auctionCache.get(id);
                if (current == null || current.isReserved() || current.isSold() || current.isExpired()
                        || current.isCollected() || current.isDeleted()) return false;
                Auction next = current.snapshot();
                next.setBuyerUuid(Objects.requireNonNull(buyer));
                replace(id, next);
                return true;
            }
        });
    }

    @Override
    public CompletableFuture<Boolean> finishBuy(UUID id, UUID buyer, boolean paid) {
        return CompletableFuture.supplyAsync(() -> {
            synchronized (this) {
                Auction current = auctionCache.get(id);
                if (current == null || !current.isReserved() || !buyer.equals(current.getBuyerUuid())) return false;
                Auction next = current.snapshot();
                if (paid) next.setSold(true);
                else next.setBuyerUuid(null);
                replace(id, next);
                return true;
            }
        });
    }
}
