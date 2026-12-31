package com.hotspotscamp.service.scraper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import org.junit.jupiter.api.Test;

import com.hotspotscamp.entity.CombatUnit;

/**
 * Verifies that MulBtlScraper reloads its snapshot when the cache TTL expires.
 */
public class MulBtlScraperCacheTest {

    @Test
    public void cacheExpiryTriggersReload() throws Exception {
        Path tmp = Files.createTempFile("mul-units-cache-test", ".json");
        try {
            String a = "{\"units\":[{\"slug\":\"unit-a\",\"name\":\"VariantA\",\"model\":\"ChassisA\",\"type\":\"BattleMech\",\"techBase\":\"Inner Sphere\",\"tonnage\":50,\"bv\":1000,\"pv\":10}]}";
            Files.writeString(tmp, a);

            // Use a very small TTL so we can trigger reload quickly.
            MulBtlScraper scraper = new MulBtlScraper(tmp.toUri().toString(), 50);

            CombatUnit first = scraper.scrape("https://masterunitlist.battletech.com/units/unit-a")
                    .blockFirst(Duration.ofSeconds(2));
            assertNotNull(first);
            assertEquals("ChassisA", first.getModel());

            // Overwrite the file with changed model and wait for TTL to expire.
            String b = "{\"units\":[{\"slug\":\"unit-a\",\"name\":\"VariantA\",\"model\":\"ChassisB\",\"type\":\"BattleMech\",\"techBase\":\"Inner Sphere\",\"tonnage\":50,\"bv\":1000,\"pv\":10}]}";
            Files.writeString(tmp, b);

            Thread.sleep(150);

            CombatUnit second = scraper.scrape("https://masterunitlist.battletech.com/units/unit-a")
                    .blockFirst(Duration.ofSeconds(2));
            assertNotNull(second);
            assertEquals("ChassisB", second.getModel());

        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (Exception e) {
                /* ignore */ }
        }
    }

    @Test
    public void modelVariantIndexIsRebuiltOnReload() throws Exception {
        Path tmp = Files.createTempFile("mul-units-index-test", ".json");
        try {
            // Initially the file has a unit under model "ChassisA".
            String a = "{\"units\":[{\"slug\":\"unit-a\",\"name\":\"VariantA\",\"model\":\"ChassisA\",\"type\":\"BattleMech\",\"techBase\":\"Inner Sphere\",\"tonnage\":50,\"bv\":1000,\"pv\":10}]}";
            Files.writeString(tmp, a);

            MulBtlScraper scraper = new MulBtlScraper(tmp.toUri().toString(), 50);

            // Prime the cache and confirm the index resolves the original model.
            CombatUnit first = scraper.findByModelAndVariant("ChassisA", "VariantA");
            assertNotNull(first);
            assertEquals("ChassisA", first.getModel());
            // The old model is no longer present once reloaded below.

            // Rewrite the file so the same slug now carries a different model,
            // then wait for the TTL to expire and force a reload.
            String b = "{\"units\":[{\"slug\":\"unit-a\",\"name\":\"VariantA\",\"model\":\"ChassisB\",\"type\":\"BattleMech\",\"techBase\":\"Inner Sphere\",\"tonnage\":50,\"bv\":1000,\"pv\":10}]}";
            Files.writeString(tmp, b);

            Thread.sleep(150);

            // After reload the index must reflect the new model and drop the old one.
            CombatUnit reloaded = scraper.findByModelAndVariant("ChassisB", "VariantA");
            assertNotNull(reloaded, "index should resolve the reloaded model");
            assertEquals("ChassisB", reloaded.getModel());

            assertNull(scraper.findByModelAndVariant("ChassisA", "VariantA"),
                    "stale model should no longer resolve after index rebuild");

        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (Exception e) {
                /* ignore */ }
        }
    }
}
