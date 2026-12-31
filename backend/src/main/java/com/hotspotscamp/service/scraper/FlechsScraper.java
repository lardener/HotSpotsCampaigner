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

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotspotscamp.entity.CombatUnit;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Scraper for forces shared from the Flechs record-sheet tool
 * (sheets.flechs.net).
 *
 * <p>
 * Flechs encodes a shared force as a cloud session referenced by a UUID in the
 * {@code f} query parameter, e.g.
 * {@code https://sheets.flechs.net/?f=10b02e58-4595-43a2-b254-05560b92134f}.
 * That UUID resolves to a publicly readable Firestore document in the
 * {@code flechs-sheets} project which contains one or more unit "sheets". Each
 * sheet embeds its complete {@code .mtf} record sheet inline under
 * {@code meta.fields.srcMTF}.</p>
 *
 * <p>
 * Because the HotSpots Campaigner UI only imports a single unit at a time, this
 * scraper imports <strong>only the first unit</strong> in the force. The
 * remaining units in the force are ignored.</p>
 */
@Component
public class FlechsScraper implements UnitScraper {

    private static final Logger log = LoggerFactory.getLogger(FlechsScraper.class);

    private static final String USER_AGENT = "Mozilla/5.0";

    /**
     * Base URL of the Firestore REST API for the Flechs sheets project. A force
     * document is read from {@code <baseUrl>/forces/<uuid>}.
     */
    private static final String DEFAULT_FIRESTORE_BASE_URL
            = "https://firestore.googleapis.com/v1/projects/flechs-sheets/databases/(default)/documents";

    private final String firestoreBaseUrl;
    private final ObjectMapper objectMapper;

    /**
     * Used to cross-reference the chassis/variant parsed from the Flechs record
     * sheet against the Master Unit List so the richer statistics (BV, PV,
     * Alpha Strike size, type, tech base, tonnage) can be attached. May be
     * {@code null} in unit tests, in which case enrichment is skipped.
     */
    private final MulBtlScraper mulBtlScraper;

    public FlechsScraper() {
        this(DEFAULT_FIRESTORE_BASE_URL, null);
    }

    @Autowired
    public FlechsScraper(@Value("${flechs.firestore.base-url:" + DEFAULT_FIRESTORE_BASE_URL + "}") String firestoreBaseUrl,
            MulBtlScraper mulBtlScraper) {
        this.firestoreBaseUrl = firestoreBaseUrl;
        this.mulBtlScraper = mulBtlScraper;
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public boolean supports(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.toLowerCase();
        return lower.contains("sheets.flechs.net") && extractForceId(url) != null;
    }

    @Override
    public Flux<CombatUnit> scrape(String url) {
        log.debug("Scraping Flechs force from URL: {}", url);
        String forceId = extractForceId(url);
        if (forceId == null || forceId.isBlank()) {
            return Flux.error(new IllegalArgumentException(
                    "Could not resolve force id (f parameter) from URL: " + url));
        }

        return Mono.fromCallable(() -> fetchFirstUnit(forceId))
                .subscribeOn(Schedulers.boundedElastic())
                .flux();
    }

    /**
     * Extract the force UUID from the {@code f} query parameter of a Flechs
     * URL, e.g. {@code .../?f=<uuid>} -> {@code <uuid>}.
     */
    public String extractForceId(String url) {
        if (url == null) {
            return null;
        }
        String param = extractRegex(url, "[?&]f=([^&#]+)");
        if (param == null) {
            return null;
        }
        try {
            return URLDecoder.decode(param, StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return param.trim();
        }
    }

    /**
     * Fetch the force document and build a {@link CombatUnit} from its first
     * sheet. Exposed for unit testing.
     */
    CombatUnit fetchFirstUnit(String forceId) throws IOException {
        String docUrl = firestoreBaseUrl + "/forces/" + forceId;
        JsonNode root = fetchJson(docUrl);

        JsonNode sheets = root.path("fields").path("sheets").path("arrayValue").path("values");
        if (!sheets.isArray() || sheets.isEmpty()) {
            throw new IllegalArgumentException("Flechs force contains no units: " + forceId);
        }

        JsonNode firstSheet = sheets.get(0);
        CombatUnit unit = parseSheet(firstSheet);
        enrichFromMul(unit);
        log.info("Imported first unit from Flechs force {}: model:{}, variant:{}, type:{}, techBase:{}, tonnage:{}, bv:{}, pv:{}, asSize:{}",
                forceId, unit.getModel(), unit.getVariant(), unit.getType(), unit.getTechBase(),
                unit.getTonnage(), unit.getBv(), unit.getPv(), unit.getAsSize());
        return unit;
    }

    /**
     * Cross-reference the unit against the Master Unit List using its chassis
     * (model) and variant, filling in any statistics that Flechs does not
     * provide (BV, PV, Alpha Strike size, type, tech base, tonnage). Fields
     * already parsed from the Flechs record sheet are preserved when MUL has no
     * matching entry.
     */
    void enrichFromMul(CombatUnit unit) {
        if (mulBtlScraper == null) {
            log.debug("No MUL scraper available; skipping MUL enrichment for {}", unit.getModel());
            return;
        }
        CombatUnit mulUnit = mulBtlScraper.findByModelAndVariant(unit.getModel(), unit.getVariant());
        if (mulUnit == null) {
            log.warn("No MUL match for Flechs unit model='{}' variant='{}'; leaving statistics unset.",
                    unit.getModel(), unit.getVariant());
            return;
        }
        // Flechs is meks-only, so the canonical type code "BM" (set during
        // parseSheet) is always correct and is intentionally not overwritten by
        // MUL's free-text type (e.g. "BattleMech").
        if (unit.getTechBase() == null) {
            unit.setTechBase(mulUnit.getTechBase());
        }
        if (unit.getTonnage() == null) {
            unit.setTonnage(mulUnit.getTonnage());
        }
        unit.setBv(mulUnit.getBv());
        unit.setPv(mulUnit.getPv());
        unit.setAsSize(mulUnit.getAsSize());
        log.debug("Enriched Flechs unit {} {} from MUL: bv={}, pv={}, asSize={}",
                unit.getModel(), unit.getVariant(), unit.getBv(), unit.getPv(), unit.getAsSize());
    }

    private JsonNode fetchJson(String docUrl) throws IOException {
        URL url = URI.create(docUrl).toURL();
        URLConnection connection = url.openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        try (InputStream in = connection.getInputStream()) {
            return objectMapper.readTree(in);
        }
    }

    /**
     * Parse a single Flechs sheet object into a {@link CombatUnit}. The sheet's
     * {@code designation} and embedded {@code meta.fields.srcMTF} record sheet
     * are used to populate the unit.
     */
    CombatUnit parseSheet(JsonNode sheet) {
        // Firestore array elements wrap the sheet in { "mapValue": { "fields": {...} } }.
        // Accept either the wrapper or the fields object directly.
        JsonNode fields = sheet.has("mapValue")
                ? sheet.path("mapValue").path("fields")
                : sheet;

        String designation = fields.path("designation").path("stringValue").asText("").trim();

        String model = designation;
        String variant = "";
        if (designation.contains(" ")) {
            int lastSpace = designation.lastIndexOf(" ");
            model = designation.substring(0, lastSpace).trim();
            variant = designation.substring(lastSpace + 1).trim();
        }

        String techBase = null;
        Integer tonnage = null;

        // 'meta' is itself a Firestore mapValue wrapper: { "mapValue": { "fields": {...} } }.
        JsonNode meta = fields.path("meta").path("mapValue").path("fields");
        String srcMtf = meta.path("srcMTF").path("stringValue").asText("");
        if (!srcMtf.isBlank()) {
            techBase = parseMtfValue(srcMtf, "TechBase");
            tonnage = parseMtfInt(srcMtf, "Mass");
        }
        if (tonnage == null && meta.path("mass").hasNonNull("integerValue")) {
            tonnage = meta.path("mass").path("integerValue").asInt();
        }

        return CombatUnit.builder()
                .model(model.isEmpty() ? variant : model)
                .variant(variant.isEmpty() ? model : variant)
                .type("BM")
                .techBase(techBase)
                .tonnage(tonnage)
                .build();
    }

    /**
     * Read a {@code Key:Value} line from an MTF record sheet.
     */
    private String parseMtfValue(String mtf, String key) {
        for (String line : mtf.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.regionMatches(true, 0, key + ":", 0, key.length() + 1)) {
                String value = trimmed.substring(key.length() + 1).trim();
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    private Integer parseMtfInt(String mtf, String key) {
        String value = parseMtfValue(mtf, key);
        if (value == null) {
            return null;
        }
        try {
            return (int) Math.round(Double.parseDouble(value.replaceAll("[^0-9.\\-]", "")));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
