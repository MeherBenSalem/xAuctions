package io.nightbeam.studio.xauctions.storage.sql;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.nightbeam.studio.xauctions.api.model.Auction;
import io.nightbeam.studio.xauctions.api.storage.StorageProvider;
import io.nightbeam.studio.xauctions.XAuctionsPlugin;
import io.nightbeam.studio.xauctions.utils.ItemSerializer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class SqlStorageProvider implements StorageProvider {

    private final XAuctionsPlugin plugin;
    private HikariDataSource dataSource;

    public SqlStorageProvider(XAuctionsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void init() {
        HikariConfig config = new HikariConfig();
        var settings = plugin.getConfig().getConfigurationSection("storage.connection");
        if (settings == null) throw new IllegalStateException("Missing storage.connection");
        String host = settings.getString("host", "localhost");
        int port = settings.getInt("port", 3306);
        String database = settings.getString("database", "xauctions");
        config.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + database);
        config.setUsername(settings.getString("username"));
        config.setPassword(settings.getString("password"));
        config.setMaximumPoolSize(settings.getInt("max-pool-size", 10));
        config.setDriverClassName("com.mysql.cj.jdbc.Driver");

        // Optimizations
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        config.addDataSourceProperty("useServerPrepStmts", "true");
        config.addDataSourceProperty("useLocalSessionState", "true");
        config.addDataSourceProperty("rewriteBatchedStatements", "true");
        config.addDataSourceProperty("cacheResultSetMetadata", "true");
        config.addDataSourceProperty("maintainTimeStats", "false"); // Improve performance

        init(new HikariDataSource(config));
    }

    void init(HikariDataSource pool) {
        dataSource = pool;
        createTable();
    }

    private void createTable() {
        String sql = "CREATE TABLE IF NOT EXISTS xauctions_data (" +
                "auction_id CHAR(36) PRIMARY KEY, " +
                "seller_uuid CHAR(36) NOT NULL, " +
                "seller_name VARCHAR(16) NOT NULL, " +
                "buyer_uuid CHAR(36), " + // New: Track who bought it
                "item_base64 TEXT NOT NULL, " +
                "price DOUBLE NOT NULL, " +
                "currency_type VARCHAR(32) DEFAULT 'vault', " + // New: Support multicurrency
                "start_time BIGINT NOT NULL, " +
                "expire_time BIGINT NOT NULL, " +
                "is_sold BOOLEAN DEFAULT FALSE, " +
                "is_collected BOOLEAN DEFAULT FALSE, " +
                "INDEX (is_sold), " +
                "INDEX (expire_time), " +
                "INDEX (seller_uuid)" +
                ");";

        try (Connection conn = dataSource.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.execute();

            // Migration for older tables if needed (simplistic check)
            try {
                conn.prepareStatement("ALTER TABLE xauctions_data ADD COLUMN currency_type VARCHAR(32) DEFAULT 'vault'")
                        .execute();
            } catch (SQLException ignored) {
                // Col exists
            }
            try {
                conn.prepareStatement("ALTER TABLE xauctions_data ADD COLUMN buyer_uuid CHAR(36)").execute();
            } catch (SQLException ignored) {
                // Col exists
            }

        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to create/update xAuctions SQL table: " + e.getMessage());
        }
    }

    @Override
    public void shutdown() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }

    @Override
    public CompletableFuture<Void> saveAuction(Auction auction) {
        return CompletableFuture.runAsync(() -> {
            String sql = "INSERT INTO xauctions_data (auction_id, seller_uuid, seller_name, item_base64, price, currency_type, start_time, expire_time, is_sold, is_collected, buyer_uuid) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?)";

            try (Connection conn = dataSource.getConnection();
                    PreparedStatement ps = conn.prepareStatement(sql)) {

                ps.setString(1, auction.getAuctionId().toString());
                ps.setString(2, auction.getSellerUuid().toString());
                ps.setString(3, auction.getSellerName());
                ps.setString(4, ItemSerializer.toBase64(auction.getItemStack()));
                ps.setDouble(5, auction.getPrice());
                ps.setString(6, auction.getCurrency());
                ps.setLong(7, auction.getStartTime());
                ps.setLong(8, auction.getExpireTime());
                ps.setBoolean(9, auction.isSold());
                ps.setBoolean(10, auction.isCollected());
                ps.setString(11, auction.getBuyerUuid() != null ? auction.getBuyerUuid().toString() : null);

                ps.executeUpdate();
            } catch (SQLException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        });
    }

    @Override
    public CompletableFuture<Boolean> reserveBuy(UUID auctionId, UUID buyerUuid) {
        return changeReservation(auctionId, buyerUuid, "UPDATE xauctions_data SET buyer_uuid=? "
                + "WHERE auction_id=? AND is_sold=false AND buyer_uuid IS NULL "
                + "AND is_collected=false AND expire_time>?", true);
    }

    @Override
    public CompletableFuture<Boolean> finishBuy(UUID auctionId, UUID buyerUuid, boolean paid) {
        return changeReservation(auctionId, buyerUuid,
                "UPDATE xauctions_data SET " + (paid ? "is_sold=true" : "buyer_uuid=NULL")
                + " WHERE buyer_uuid=? AND auction_id=? AND is_sold=false", false);
    }

    private CompletableFuture<Boolean> changeReservation(UUID id, UUID buyer, String sql, boolean reserve) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection conn = dataSource.getConnection();
                    PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, buyer.toString());
                ps.setString(2, id.toString());
                if (reserve) ps.setLong(3, System.currentTimeMillis());
                return ps.executeUpdate() == 1;
            } catch (SQLException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        });
    }

    @Override
    public CompletableFuture<Void> updateAuction(Auction auction) {
        return CompletableFuture.runAsync(() -> {
            String sql = "UPDATE xauctions_data SET is_collected=?, expire_time=? "
                    + "WHERE auction_id=? AND is_sold=? AND is_collected=false AND (buyer_uuid IS NULL OR is_sold=true)";
            try (Connection conn = dataSource.getConnection();
                    PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setBoolean(1, auction.isCollected());
                ps.setLong(2, auction.getExpireTime());
                ps.setString(3, auction.getAuctionId().toString());
                ps.setBoolean(4, auction.isSold());
                if (ps.executeUpdate() != 1) throw new IllegalStateException("Listing changed");
            } catch (SQLException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        });
    }

    @Override
    public CompletableFuture<Void> deleteAuction(UUID auctionId) {
        return CompletableFuture.runAsync(() -> {
            try (Connection conn = dataSource.getConnection();
                    PreparedStatement ps = conn.prepareStatement("DELETE FROM xauctions_data WHERE auction_id=? AND (buyer_uuid IS NULL OR is_sold=true)")) {
                ps.setString(1, auctionId.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                e.printStackTrace();
            }
        });
    }

    @Override
    public CompletableFuture<List<Auction>> loadActiveAuctions() {
        return CompletableFuture.supplyAsync(() -> {
            List<Auction> auctions = new ArrayList<>();
            // Select NOT sold and NOT expired
            String sql = "SELECT * FROM xauctions_data WHERE is_sold=false AND is_collected=false AND buyer_uuid IS NULL AND expire_time > ?";
            try (Connection conn = dataSource.getConnection();
                    PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, System.currentTimeMillis());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        auctions.add(mapResultSetToAuction(rs));
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Error loading active auctions: " + e.getMessage());
            }
            return auctions;
        });
    }

    @Override
    public CompletableFuture<List<Auction>> loadPlayerAuctions(UUID sellerUuid) {
        return CompletableFuture.supplyAsync(() -> {
            List<Auction> auctions = new ArrayList<>();
            String sql = "SELECT * FROM xauctions_data WHERE seller_uuid=? AND (buyer_uuid IS NULL OR is_sold=true)";
            try (Connection conn = dataSource.getConnection();
                    PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, sellerUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        auctions.add(mapResultSetToAuction(rs));
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Error loading player auctions: " + e.getMessage());
            }
            return auctions;
        });
    }

    private Auction mapResultSetToAuction(ResultSet rs) throws SQLException {
        String buyerIdStr = rs.getString("buyer_uuid");
        UUID buyerUuid = (buyerIdStr != null && !buyerIdStr.isEmpty()) ? UUID.fromString(buyerIdStr) : null;

        // Handle currency default for bad data
        String currency = rs.getString("currency_type");
        if (currency == null)
            currency = "vault";

        return Auction.builder()
                .auctionId(UUID.fromString(rs.getString("auction_id")))
                .sellerUuid(UUID.fromString(rs.getString("seller_uuid")))
                .sellerName(rs.getString("seller_name"))
                .buyerUuid(buyerUuid)
                .itemStack(ItemSerializer.fromBase64(rs.getString("item_base64")))
                .price(rs.getDouble("price"))
                .currency(currency)
                .startTime(rs.getLong("start_time"))
                .expireTime(rs.getLong("expire_time"))
                .sold(rs.getBoolean("is_sold"))
                .collected(rs.getBoolean("is_collected"))
                .type(Auction.AuctionType.BIN) // Default to BIN for now
                .build();
    }

    @Override
    public void invalidateCache(UUID auctionId) {
        // No-op for SQL, we query fresh or use short-lived local cache in GUI
    }
}
