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
package com.hotspotscamp.api;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

import com.hotspotscamp.dto.EmployerMarket;
import com.hotspotscamp.entity.CampaignMarket;
import com.hotspotscamp.entity.CombatUnit;
import com.hotspotscamp.enums.MarketType;
import com.hotspotscamp.enums.RuleSet;
import com.hotspotscamp.service.CampaignService;
import com.hotspotscamp.service.MarketService;

import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

@Controller
@RequiredArgsConstructor
public class MarketGraphQLController {

    private final MarketService marketService;
    private final CampaignService campaignService;

    @QueryMapping
    public Mono<CampaignMarket> campaignMarket(@Argument UUID campaignId) {
        return marketService.getMarket(campaignId);
    }

    @SchemaMapping(typeName = "CampaignMarket")
    public List<EmployerMarket> employerMarkets(CampaignMarket market) {
        if (market.getEmployerMarkets() == null) {
            return List.of();
        }
        return market.getEmployerMarkets().entrySet().stream()
                .map(e -> new EmployerMarket(e.getKey(), e.getValue()))
                .toList();
    }

    /**
     * Imports units from an external URL into a campaign market listing.
     * Requires the caller to be the theater manager.
     */
    @MutationMapping
    public Mono<String> importUnitsToMarket(
            @Argument UUID campaignId,
            @Argument String url,
            @Argument MarketType marketType,
            @Argument RuleSet ruleSet,
            Principal principal) {
        if (principal == null) {
            return Mono.error(new RuntimeException("Authentication required"));
        }
        return campaignService.requireCampaignManager(campaignId, principal.getName())
                .flatMap(__ -> marketService.importUnitsToMarkdown(campaignId, url, marketType, ruleSet));
    }

    /**
     * Saves a markdown listing for a campaign market slot.
     * Requires the caller to be the theater manager.
     */
    @MutationMapping
    public Mono<Boolean> saveMarketMarkdown(
            @Argument UUID campaignId,
            @Argument MarketType marketType,
            @Argument String markdown,
            @Argument UUID factionId,
            Principal principal) {
        if (principal == null) {
            return Mono.error(new RuntimeException("Authentication required"));
        }
        return campaignService.requireCampaignManager(campaignId, principal.getName())
                .flatMap(__ -> marketService.saveMarketMarkdown(campaignId, marketType, markdown, factionId))
                .map(m -> true);
    }

    /**
     * Generates a unit market link from a scraper URL.
     * Requires authentication to prevent misuse.
     */
    @MutationMapping
    public Mono<String> generateUnitMarketLink(@Argument String url, Principal principal) {
        if (principal == null) {
            return Mono.error(new RuntimeException("Authentication required"));
        }
        return marketService.generateUnitMarketLink(url);
    }

    /**
     * Generates a pilot market link from a URL.
     * Requires authentication to prevent misuse.
     */
    @MutationMapping
    public Mono<String> generatePilotMarketLink(@Argument String url, Principal principal) {
        if (principal == null) {
            return Mono.error(new RuntimeException("Authentication required"));
        }
        return Mono.just(marketService.generatePilotMarketLink(url));
    }

    /**
     * Generates a random pilot hire link for a campaign.
     * Requires the caller to be the theater manager.
     */
    @MutationMapping
    public Mono<String> generateRandomPilotLink(
            @Argument UUID campaignId,
            @Argument String weightClass,
            Principal principal) {
        if (principal == null) {
            return Mono.error(new RuntimeException("Authentication required"));
        }
        return campaignService.requireCampaignManager(campaignId, principal.getName())
                .map(__ -> marketService.generatePilotHireLink(campaignId, weightClass));
    }

    /**
     * Performs a Scrapper's Yard unit draw for a campaign.
     * Requires the caller to be the theater manager.
     */
    @MutationMapping
    public Mono<CombatUnit> scrapperDraw(@Argument UUID campaignId, Principal principal) {
        if (principal == null) {
            return Mono.error(new RuntimeException("Authentication required"));
        }
        return campaignService.requireCampaignManager(campaignId, principal.getName())
                .flatMap(__ -> marketService.scrapperDraw(campaignId));
    }
}
