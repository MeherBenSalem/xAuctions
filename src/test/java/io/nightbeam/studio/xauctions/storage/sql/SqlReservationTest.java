package io.nightbeam.studio.xauctions.storage.sql;

import com.zaxxer.hikari.HikariDataSource;
import io.nightbeam.studio.xauctions.api.model.Auction;
import org.junit.jupiter.api.Test;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SqlReservationTest {
    @Test void onlyOwnerCanFinishAndStaleUpdatesCannotReopen() {
        try (var pool = new HikariDataSource()) {
            pool.setJdbcUrl("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
            var store = new SqlStorageProvider(null);
            store.init(pool);
            UUID id = UUID.randomUUID(), seller = UUID.randomUUID();
            UUID a = UUID.randomUUID(), b = UUID.randomUUID();
            Auction listing = Auction.builder().auctionId(id).sellerUuid(seller).sellerName("seller")
                    .expireTime(Long.MAX_VALUE).currency("vault").build();
            store.saveAuction(listing).join();
            var left = store.reserveBuy(id, a);
            var right = store.reserveBuy(id, b);
            assertNotEquals(left.join(), right.join());
            UUID winner = left.join() ? a : b;
            UUID loser = left.join() ? b : a;
            assertTrue(store.loadActiveAuctions().join().isEmpty());
            assertTrue(store.loadPlayerAuctions(seller).join().isEmpty());
            assertThrows(java.util.concurrent.CompletionException.class, () -> store.updateAuction(listing).join());
            assertFalse(store.finishBuy(id, loser, true).join());
            assertTrue(store.finishBuy(id, winner, false).join());
            assertEquals(1, store.loadActiveAuctions().join().size());
            assertTrue(store.reserveBuy(id, loser).join());
            assertTrue(store.finishBuy(id, loser, true).join());
            assertFalse(store.finishBuy(id, loser, false).join());
            assertFalse(store.reserveBuy(id, winner).join());
            Auction sold = store.loadPlayerAuctions(seller).join().get(0);
            assertTrue(sold.isSold());
            assertEquals(loser, sold.getBuyerUuid());
        }
    }
}
