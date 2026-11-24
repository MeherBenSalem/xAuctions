package io.nightbeam.studio.xauctions.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The YAML files shipped in the jar parse, and config.yml has the settings PluginConfig reads. */
class BundledConfigTest {

    private static final Path RESOURCES = Path.of("src", "main", "resources");

    private static YamlConfiguration load(Path file) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(Files.readString(file));
        return yaml;
    }

    @Test
    void everyBundledYamlFileParses() throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(RESOURCES)) {
            files = walk.filter(p -> p.toString().endsWith(".yml") && !p.endsWith("plugin.yml")).toList();
        }
        assertFalse(files.isEmpty());
        for (Path file : files) {
            assertDoesNotThrow(() -> load(file), () -> file + " does not parse");
        }
    }

    @Test
    void configHasTheAuctionSettings() throws Exception {
        YamlConfiguration config = load(RESOURCES.resolve("config.yml"));
        for (String key : List.of("auction-settings.default-duration", "auction-settings.listing-fee",
                "auction-settings.max-auctions", "auction-settings.min-price", "auction-settings.max-price",
                "storage.type", "economy.provider")) {
            assertTrue(config.contains(key), "config.yml is missing " + key);
        }
        assertTrue(config.getDouble("auction-settings.min-price") <= config.getDouble("auction-settings.max-price"));
        assertTrue(config.getLong("auction-settings.default-duration") > 0);
    }

    @Test
    void defaultStorageAndEconomyAreKnownOptions() throws Exception {
        YamlConfiguration config = load(RESOURCES.resolve("config.yml"));
        assertTrue(List.of("json", "mysql", "mariadb", "postgresql", "sqlite").contains(config.getString("storage.type")));
        assertTrue(List.of("vault", "playerpoints", "donutcore").contains(config.getString("economy.provider")));
    }
}
