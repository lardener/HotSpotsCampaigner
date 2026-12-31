/*
 * HotSpots Campaigner - Battletech Mercenaries campaign management SaaS.
 * Copyright (C) 2026 Jose Ferrer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.hotspotscamp.service.scraper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotspotscamp.entity.CombatUnit;

class FlechsScraperTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final FlechsScraper scraper = new FlechsScraper();

    @Test
    void supports_returnsTrueForFlechsForceUrls() {
        assertTrue(scraper.supports("https://sheets.flechs.net/?f=10b02e58-4595-43a2-b254-05560b92134f"));
        assertTrue(scraper.supports("https://sheets.flechs.net/?tab=x&f=abc-123"));
        assertFalse(scraper.supports("https://sheets.flechs.net/"));
        assertFalse(scraper.supports("https://sheets.flechs.net/?vf=abc-123"));
        assertFalse(scraper.supports("https://mekbay.com/?shareUnit=AXM"));
        assertFalse(scraper.supports(null));
    }

    @Test
    void extractForceId_extractsUuidParameter() {
        assertEquals("10b02e58-4595-43a2-b254-05560b92134f",
                scraper.extractForceId("https://sheets.flechs.net/?f=10b02e58-4595-43a2-b254-05560b92134f"));
        assertEquals("abc-123", scraper.extractForceId("https://sheets.flechs.net/?tab=x&f=abc-123&y=z"));
        assertNull(scraper.extractForceId("https://sheets.flechs.net/?vf=abc-123"));
        assertNull(scraper.extractForceId(null));
    }

    @Test
    void parseSheet_readsFirstUnitDesignationAndMtf() throws Exception {
        String mtf = String.join("\n",
                "Version:1.0",
                "Marauder",
                "MAD-5M",
                "",
                "Config:Biped",
                "TechBase:Inner Sphere",
                "Era:3051",
                "",
                "Mass:75",
                "Engine:300 XL Engine");

        String json = """
                {
                  "fields": {
                    "sheets": {
                      "arrayValue": {
                        "values": [
                          {
                            "mapValue": {
                              "fields": {
                                "designation": { "stringValue": "Marauder MAD-5M" },
                                "meta": {
                                  "mapValue": {
                                    "fields": {
                                      "mass": { "integerValue": "75" },
                                      "srcMTF": { "stringValue": %s }
                                    }
                                  }
                                }
                              }
                            }
                          },
                          {
                            "mapValue": {
                              "fields": {
                                "designation": { "stringValue": "Warhammer WHM-7CS" }
                              }
                            }
                          }
                        ]
                      }
                    }
                  }
                }
                """.formatted(quote(mtf));

        JsonNode root = MAPPER.readTree(json);
        JsonNode sheets = root.path("fields").path("sheets").path("arrayValue").path("values");
        // parseSheet unwraps the Firestore mapValue wrapper itself.
        JsonNode sheet0 = sheets.get(0);
        CombatUnit unit = scraper.parseSheet(sheet0);

        assertNotNull(unit);
        assertEquals("Marauder", unit.getModel());
        assertEquals("MAD-5M", unit.getVariant());
        assertEquals("BM", unit.getType());
        assertEquals("Inner Sphere", unit.getTechBase());
        assertEquals(75, unit.getTonnage());
    }

    @Test
    void parseSheet_fallsBackToMetaMassWhenMtfMissing() throws Exception {
        String json = """
                {
                  "mapValue": {
                    "fields": {
                      "designation": { "stringValue": "Marauder MAD-5M" },
                      "meta": {
                        "mapValue": {
                          "fields": {
                            "mass": { "integerValue": "75" }
                          }
                        }
                      }
                    }
                  }
                }
                """;
        JsonNode sheet = MAPPER.readTree(json).path("mapValue").path("fields");
        CombatUnit unit = scraper.parseSheet(sheet);

        assertEquals("Marauder", unit.getModel());
        assertEquals("MAD-5M", unit.getVariant());
        assertEquals(75, unit.getTonnage());
        assertNull(unit.getTechBase());
    }

    @Test
    void enrichFromMul_fillsStatisticsFromMulSnapshot() {
        // Use the real MUL classpath snapshot to verify cross-referencing.
        MulBtlScraper mul = new MulBtlScraper();
        FlechsScraper enrichedScraper = new FlechsScraper(
                "https://firestore.googleapis.com/v1/projects/flechs-sheets/databases/(default)/documents",
                mul);

        // A unit parsed from Flechs only carries model/variant/techBase/tonnage/type.
        CombatUnit unit = CombatUnit.builder()
                .model("Marauder")
                .variant("MAD-5M")
                .type("BM")
                .techBase("Inner Sphere")
                .tonnage(75)
                .build();

        enrichedScraper.enrichFromMul(unit);

        // MUL-only statistics are now populated.
        assertEquals(1471, unit.getBv());
        assertEquals(33, unit.getPv());
        assertEquals(3, unit.getAsSize());
        // Type stays the canonical Flechs code, not MUL's free-text "BattleMech".
        assertEquals("BM", unit.getType());
        // Existing fields are preserved.
        assertEquals("Inner Sphere", unit.getTechBase());
        assertEquals(75, unit.getTonnage());
    }

    @Test
    void enrichFromMul_isNoOpWhenMulScraperAbsent() {
        // The no-arg constructor leaves the MUL scraper null; enrichment must
        // not throw and must leave statistics unset.
        CombatUnit unit = CombatUnit.builder()
                .model("Marauder")
                .variant("MAD-5M")
                .type("BM")
                .build();

        scraper.enrichFromMul(unit);

        assertNull(unit.getBv());
        assertNull(unit.getPv());
        assertNull(unit.getAsSize());
    }

    @Test
    void enrichFromMul_leavesStatisticsUnsetWhenNoMulMatch() {
        MulBtlScraper mul = new MulBtlScraper();
        FlechsScraper enrichedScraper = new FlechsScraper(
                "https://firestore.googleapis.com/v1/projects/flechs-sheets/databases/(default)/documents",
                mul);

        CombatUnit unit = CombatUnit.builder()
                .model("Nonexistent Chassis")
                .variant("XYZ-000")
                .type("BM")
                .build();

        enrichedScraper.enrichFromMul(unit);

        assertNull(unit.getBv());
        assertNull(unit.getPv());
        assertNull(unit.getAsSize());
    }

    private static String quote(String s) {
        return MAPPER.valueToTree(s).toString();
    }
}
