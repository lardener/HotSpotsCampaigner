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
import java.net.URI;
import java.util.Objects;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.hotspotscamp.entity.CombatUnit;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Scraper for Mordel.net TRO pages.
 */
@Component
public class MordelScraper implements UnitScraper {

    private static final Logger log = LoggerFactory.getLogger(MordelScraper.class);

    @Override
    public boolean supports(String url) {
        if (url == null) return false;
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme())
                    && host != null
                    && (host.equalsIgnoreCase("mordel.net")
                            || host.equalsIgnoreCase("www.mordel.net"));
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public Flux<CombatUnit> scrape(String url) {
        log.info("Scraping Mordel unit from URL: {}", url);
        return Mono.fromCallable(() -> fetchAndParse(url))
                .subscribeOn(Schedulers.boundedElastic())
                .flux();
    }

    private CombatUnit fetchAndParse(String url) throws IOException {
        // Connect with a user agent to avoid bot blocking
        Document doc = Jsoup.connect(url)
                .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .get();

        Element troCell = doc.getElementById("trocell");
        if (troCell == null) {
            log.warn("Mordel Scraper: Target element '#trocell' not found at URL: {}", url);
        }
        String troContent = troCell != null ? troCell.text() : "";
        log.debug("TRO content: {}", troContent.substring(0, 200));
        String model = Objects.requireNonNullElse(extractRegex(troContent, "Name/Model:\\s*(.+?)(?=\\s*Designer:|$)"), "UNKNOWN MODEL").trim();
        log.debug("model extracted: {}", model);
        String variant = "";

        // Mordel titles usually follow "Model Variant" pattern, e.g., "Catapult CPLT-C1"
        if (model.contains(" ")) {
            int lastSpace = model.lastIndexOf(" ");
            variant = model.substring(lastSpace + 1).trim();
            model = model.substring(0, lastSpace).trim();
        }

        String type = parseUnitTypeFromUrl(url);
        String techBase = extractRegex(troContent, "Technology:\\s*(.+?)(?=\\s*Technology Rating:|$)");
        if (Objects.requireNonNullElse(techBase, "").contains("Mixed")) {
            techBase = "Mixed";
        }
        Integer tonnage = parseSafeInt(extractRegex(troContent, "Tonnage:\\s*(\\d+)"));
        Integer bv = parseSafeInt(extractRegex(troContent, "Battle Value:\\s*([\\d,]+)"));

        // Alpha Strike data (if available on the TRO page)
        Integer pv = parseSafeInt(extractRegex(troContent, "Point Value \\(PV\\):\\s*(\\d+)"));
        Integer size = parseSafeInt(extractRegex(troContent, "\\sSZ:\\s*(\\d+)"));

        return CombatUnit.builder()
                .model(model)
                .variant(variant)
                .type(type)
                .techBase(techBase)
                .tonnage(tonnage)
                .bv(bv)
                .pv(pv)
                .asSize(size)
                .build();
    }

    private String parseUnitTypeFromUrl(String url) {
        if (url.contains("ut=bm")) {
            return "BM";
        }
        if (url.contains("ut=cv")) {
            return "CV";
        }
        if (url.contains("ut=pm")) {
            return "PM";
        }
        if (url.contains("ut=ba")) {
            return "BA";
        }
        if (url.contains("ut=ci")) {
            return "CI";
        }
        if (url.contains("ut=im")) {
            return "IM";
        }
        return "BM";
    }

}
