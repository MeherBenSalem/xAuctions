package io.nightbeam.studio.xauctions.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModrinthUpdateCheckerTest {

    @Test
    void newerVersionsCompareNumerically() {
        assertTrue(ModrinthUpdateChecker.isNewer("1.3.1", "1.3.0"));
        assertTrue(ModrinthUpdateChecker.isNewer("1.10.0", "1.9.9"));
        assertTrue(ModrinthUpdateChecker.isNewer("2.0", "1.99.99"));
        assertTrue(ModrinthUpdateChecker.isNewer("1.3.0.1", "1.3.0"));
    }

    @Test
    void sameOrOlderVersionsAreNotNewer() {
        assertFalse(ModrinthUpdateChecker.isNewer("1.3.0", "1.3.0"));
        assertFalse(ModrinthUpdateChecker.isNewer("1.3", "1.3.0"));
        assertFalse(ModrinthUpdateChecker.isNewer("1.2.9", "1.3.0"));
    }

    @Test
    void prefixesAndSuffixesAreIgnored() {
        assertTrue(ModrinthUpdateChecker.isNewer("v1.4.0", "1.3.0"));
        assertFalse(ModrinthUpdateChecker.isNewer("1.3.0-SNAPSHOT", "1.3.0"));
    }

    @Test
    void unparseableVersionsAreNeverNewer() {
        assertFalse(ModrinthUpdateChecker.isNewer(null, "1.3.0"));
        assertFalse(ModrinthUpdateChecker.isNewer("1.4.0", null));
    }

    @Test
    void picksTheHighestReleaseAndSkipsBetas() {
        String json = "[{\"version_number\":\"1.3.0\",\"version_type\":\"release\"},"
                + "{\"version_number\":\"1.5.0-beta\",\"version_type\":\"beta\"},"
                + "{\"version_number\":\"1.4.2\",\"version_type\":\"release\"},"
                + "{\"version_number\":\"1.4.10\",\"version_type\":\"release\"}]";
        assertEquals("1.4.10", ModrinthUpdateChecker.parseLatestReleaseVersion(json));
    }

    @Test
    void noReleaseMeansNoVersion() {
        assertNull(ModrinthUpdateChecker.parseLatestReleaseVersion(null));
        assertNull(ModrinthUpdateChecker.parseLatestReleaseVersion(""));
        assertNull(ModrinthUpdateChecker.parseLatestReleaseVersion("[]"));
        assertNull(ModrinthUpdateChecker.parseLatestReleaseVersion(
                "[{\"version_number\":\"2.0.0-alpha\",\"version_type\":\"alpha\"}]"));
    }
}
