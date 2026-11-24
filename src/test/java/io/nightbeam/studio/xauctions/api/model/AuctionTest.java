package io.nightbeam.studio.xauctions.api.model;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuctionTest {

    @Test
    void builderSetsEveryField() {
        UUID id = UUID.randomUUID();
        UUID seller = UUID.randomUUID();
        Auction auction = Auction.builder()
                .auctionId(id)
                .sellerUuid(seller)
                .sellerName("Steve")
                .price(250.5)
                .startTime(1_000L)
                .expireTime(2_000L)
                .type(Auction.AuctionType.BIN)
                .currency("vault")
                .build();
        assertEquals(id, auction.getAuctionId());
        assertEquals(seller, auction.getSellerUuid());
        assertEquals("Steve", auction.getSellerName());
        assertEquals(250.5, auction.getPrice());
        assertEquals(1_000L, auction.getStartTime());
        assertEquals(2_000L, auction.getExpireTime());
        assertEquals("vault", auction.getCurrency());
        assertNull(auction.getBuyerUuid());
        assertFalse(auction.isSold());
        assertFalse(auction.isCollected());
        assertFalse(auction.isDeleted());
    }

    @Test
    void expiryFollowsTheClock() {
        long now = System.currentTimeMillis();
        assertTrue(Auction.builder().expireTime(now - 60_000L).build().isExpired());
        assertFalse(Auction.builder().expireTime(now + 60_000L).build().isExpired());
    }

    @Test
    void saleStateCanBeUpdated() {
        Auction auction = Auction.builder().expireTime(5L).build();
        UUID buyer = UUID.randomUUID();
        auction.setBuyerUuid(buyer);
        auction.setSold(true);
        auction.setCollected(true);
        auction.setExpireTime(10L);
        assertEquals(buyer, auction.getBuyerUuid());
        assertTrue(auction.isSold());
        assertTrue(auction.isCollected());
        assertEquals(10L, auction.getExpireTime());
    }
}
