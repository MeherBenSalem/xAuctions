package io.nightbeam.studio.xauctions.api.storage;

import io.nightbeam.studio.xauctions.api.model.Auction;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface StorageProvider {

    void init();

    void shutdown();

    /**
     * Save a new auction to the database.
     */
    CompletableFuture<Void> saveAuction(Auction auction);

    /**
     * Update an existing auction state.
     */
    CompletableFuture<Void> updateAuction(Auction auction);

    /**
     * Delete an auction permanently (or soft delete).
     */
    CompletableFuture<Void> deleteAuction(UUID auctionId);

    /**
     * Load all active auctions for the global list.
     */
    CompletableFuture<List<Auction>> loadActiveAuctions();

    /**
     * Load expired or sold auctions for a specific player (Collection Bin).
     */
    CompletableFuture<List<Auction>> loadPlayerAuctions(UUID sellerUuid);

    /**
     * Invalidate local cache for an auction (used by multi-server sync).
     */
    void invalidateCache(UUID auctionId);

    /** Claim an active listing without marking it sold. */
    CompletableFuture<Boolean> reserveBuy(UUID auctionId, UUID buyerUuid);

    /** Only the reservation owner can settle or release. Unknown outcomes stay reserved. */
    CompletableFuture<Boolean> finishBuy(UUID auctionId, UUID buyerUuid, boolean paid);

    /** Legacy operation for callers that have already settled payment. */
    @Deprecated
    default CompletableFuture<Boolean> attemptBuy(UUID auctionId, UUID buyerUuid) {
        return reserveBuy(auctionId, buyerUuid).thenCompose(won -> won
                ? finishBuy(auctionId, buyerUuid, true) : CompletableFuture.completedFuture(false));
    }
}
