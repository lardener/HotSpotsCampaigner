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
package com.hotspotscamp.service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;

import com.hotspotscamp.dto.ActiveCampaignSummary;
import com.hotspotscamp.dto.CampaignCreateInput;
import com.hotspotscamp.dto.CampaignMetadata;
import com.hotspotscamp.dto.CampaignProposal;
import com.hotspotscamp.dto.GeneratedTrack;
import com.hotspotscamp.dto.ruleConfiguration.EmployerEntry;
import com.hotspotscamp.dto.ruleConfiguration.MissionMetadata;
import com.hotspotscamp.dto.ruleConfiguration.ResolvedStepEntry;
import com.hotspotscamp.entity.Campaign;
import com.hotspotscamp.entity.CampaignFaction;
import com.hotspotscamp.entity.CampaignInvite;
import com.hotspotscamp.entity.CampaignTrack;
import com.hotspotscamp.entity.Contract;
import com.hotspotscamp.entity.Detachment;
import com.hotspotscamp.repository.CampaignFactionRepository;
import com.hotspotscamp.repository.CampaignInviteRepository;
import com.hotspotscamp.repository.CampaignRepository;
import com.hotspotscamp.repository.CampaignTrackRepository;
import com.hotspotscamp.repository.ContractRepository;
import com.hotspotscamp.repository.DetachmentRepository;
import com.hotspotscamp.util.RulesConstants;

import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
@RequiredArgsConstructor
public class CampaignService {

    private static final Logger log = LoggerFactory.getLogger(CampaignService.class);

    private final CampaignRepository campaignRepository;
    private final CampaignFactionRepository campaignFactionRepository;
    private final CampaignTrackRepository campaignTrackRepository;
    private final ContractRepository contractRepository;
    private final CampaignInviteRepository campaignInviteRepository;
    private final DetachmentRepository detachmentRepository;
    private final DetachmentService detachmentService;
    private final UserService userService;
    private final InviteService inviteService;
    private final RuleConfigurationService configService;
    private final CampaignGenerationService generationService;
    private final TrackManagementService trackManagementService;
    private final TransactionalOperator transactionalOperator;

    // --- Metadata and Summaries ---
    public CampaignMetadata getCampaignMetadata() {
        return new CampaignMetadata(
                new MissionMetadata(configService.getAvailablePrimaryMissions(), configService.getAvailableOpponentMissions()),
                configService.getAvailableTrackTypes(), configService.getAvailableFactions(),
                configService.getEmployerTableConfig().entries().stream().map(EmployerEntry::type).distinct().sorted().toList(),
                configService.getResolvedStepsTable().entrySet().stream().map(e -> new ResolvedStepEntry(e.getKey(), e.getValue())).toList(),
                RulesConstants.UNIT_TYPES, RulesConstants.TECH_BASES, RulesConstants.UNIT_STATUS_OPTIONS,
                configService.getRepairMultiplier("armor"), configService.getRepairMultiplier("internal"), configService.getRepairMultiplier("crippled"), configService.getRepairMultiplier("destroyed"),
                configService.getRepairMultiplier("nonMech"), configService.getRepairMultiplier("mixedTech"), configService.getRepairMultiplier("clanTech"),
                configService.getActivityCost("omnimechReconfigure"),
                configService.getActivityCostInt("purchaseUnit"),
                configService.getActivityCostInt("sellUnit"),
                configService.getActivityCostInt("rearmTon"),
                configService.getActivityCostInt("rearmAS"),
                configService.getActivityCostInt("hireMechWarrior"),
                configService.getActivityCostInt("hireNamedPilot"),
                configService.getActivityCostInt("hireBattleArmor"),
                configService.getActivityCostInt("healWound"),
                configService.getActivityCostInt("healMonth"),
                configService.getActivityCostInt("healBattleArmor"),
                configService.getActivityCostInt("trainCommander"),
                configService.getActivityCostInt("changeFormation"),
                configService.getActivityCostInt("learnAbility1"),
                configService.getActivityCostInt("learnAbility2"),
                configService.getActivityCostInt("learnAbility3"),
                configService.getActivityCostInt("replaceAbility")
        );
    }

    public Flux<ActiveCampaignSummary> getParticipatingCampaigns(UUID commandId) {
        log.trace("[TRACE] Starting getParticipatingCampaigns: commandId={}", commandId);
        return detachmentRepository.findAllByMercenaryCommandId(commandId)
                .map(Detachment::getCampaignId)
                .distinct()
                .flatMap(campaignRepository::findById)
                .flatMap(c -> contractRepository.findAllByCampaignId(c.getId()).collectList()
                .map(contracts -> {
                    String primary = contracts.stream().filter(con -> Boolean.TRUE.equals(con.getPrimaryContract())).map(Contract::getEmployerCategory).findFirst().orElse("Unknown");
                    String secondary = contracts.stream().filter(con -> Boolean.FALSE.equals(con.getPrimaryContract())).map(Contract::getEmployerCategory).findFirst().orElse("Unknown");
                    return new ActiveCampaignSummary(c.getId(), c.getName(), c.getSystemName(), c.getTrackCount(), primary, secondary);
                }))
                .doOnTerminate(() -> log.trace("[TRACE] Finished getParticipatingCampaigns"));
    }

    // --- Repository Delegation Methods ---
    public Flux<Campaign> findAllByStatus(String status, int limit, int offset) {
        return campaignRepository.findAllByStatus(status, limit, offset);
    }

    public Flux<Campaign> findAllByManagerId(String managerId) {
        return campaignRepository.findAllByManagerId(managerId);
    }

    public Flux<Campaign> findAllByManagerIdAndStatus(String managerId, String status) {
        return campaignRepository.findAllByManagerIdAndStatus(managerId, status);
    }

    public Mono<Campaign> findById(UUID id) {
        return campaignRepository.findById(id);
    }

    /**
     * Resolves the user and asserts they are the theater manager of the given
     * campaign. Returns the {@link Campaign} on success, or fails with a
     * {@link RuntimeException} if access is denied. Used to guard market
     * write operations against unauthorized callers.
     */
    public Mono<Campaign> requireCampaignManager(UUID campaignId, String userId) {
        return userService.resolveOrCreateUser(userId)
                .switchIfEmpty(Mono.error(new RuntimeException("Access Denied: User not found.")))
                .flatMap(user -> campaignRepository.findById(campaignId)
                .switchIfEmpty(Mono.error(new RuntimeException("Campaign not found: " + campaignId)))
                .map(camp -> {
                    if (!camp.getManagerId().equals(user.getId().toString())) {
                        throw new RuntimeException("Access Denied: Only the theater manager can perform this operation.");
                    }
                    return camp;
                }));
    }

    public Mono<String> getPrimaryEmployer(UUID campaignId) {
        return contractRepository.findAllByCampaignId(campaignId)
                .filter(c -> Boolean.TRUE.equals(c.getPrimaryContract()))
                .map(Contract::getEmployerCategory)
                .next()
                .defaultIfEmpty("Unknown");
    }

    public Mono<String> getSecondaryEmployer(UUID campaignId) {
        return contractRepository.findAllByCampaignId(campaignId)
                .filter(c -> Boolean.FALSE.equals(c.getPrimaryContract()))
                .map(Contract::getEmployerCategory)
                .next()
                .defaultIfEmpty("Unknown");
    }

    public Flux<Detachment> getParticipatingDetachments(UUID campaignId) {
        return detachmentRepository.findAllByCampaignId(campaignId);
    }

    public Flux<CampaignTrack> getTracks(UUID campaignId) {
        return campaignTrackRepository.findAllByCampaignId(campaignId);
    }

    public Flux<CampaignFaction> getFactions(UUID campaignId) {
        return campaignFactionRepository.findAllByCampaignId(campaignId);
    }

    public Mono<String> getFactionNameById(UUID factionId) {
        return campaignFactionRepository.findById(factionId)
                .map(CampaignFaction::getFactionName)
                .defaultIfEmpty("Unknown");
    }

    public Flux<Contract> getContracts(UUID campaignId) {
        return contractRepository.findAllByCampaignId(campaignId);
    }

    // --- Generation Logic ---
    public CampaignProposal generateProposal(CampaignCreateInput input) {
        return generationService.generateProposal(input);
    }

    public List<GeneratedTrack> generateTracks(String missionType, String commandRights, String oppCommandRights, int count, List<GeneratedTrack> existing) {
        return generationService.generateTracks(missionType, commandRights, oppCommandRights, count, existing);
    }

    // --- Operational Track Management ---
    public Mono<Campaign> reconcileTracks(Campaign camp, int newCount) {
        return trackManagementService.reconcileTracks(camp, newCount)
                .transformDeferred(transactionalOperator::transactional);
    }

    public Mono<Campaign> generateDoblessCampaign(String managerId, CampaignCreateInput input) {
        return userService.resolveOrCreateUser(managerId).flatMap(user -> {
            if (!"ROLE_AUTHENTICATED".equals(user.getRole())) {
                return Mono.error(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Only Managers can create campaigns"));
            }

            CampaignProposal proposal = generationService.generateProposal(input);
            Campaign campaign = proposal.campaign();
            campaign.setId(campaign.getId() == null ? UUID.randomUUID() : campaign.getId());
            campaign.setManagerId(user.getId().toString());
            campaign.setNew(true);
            campaign.setStatus(input.status() != null && !input.status().isBlank() ? input.status() : "ACTIVE");

            return campaignRepository.save(campaign).onErrorResume(DuplicateKeyException.class, e -> campaignRepository.findById(Objects.requireNonNull(campaign.getId())))
                    .flatMap(saved -> {
                        CampaignFaction f1 = CampaignFaction.builder().id(UUID.randomUUID()).campaignId(saved.getId()).factionName(proposal.employer()).offersContracts(true).isNew(true).build();
                        CampaignFaction f2 = CampaignFaction.builder().id(UUID.randomUUID()).campaignId(saved.getId()).factionName(proposal.opponent()).offersContracts(true).isNew(true).build();

                        return campaignFactionRepository.saveAll(Objects.requireNonNull(List.of(f1, f2))).collectList()
                                .flatMap(factions -> {
                                    Flux<Contract> conFlux = Flux.fromIterable(proposal.contracts()).zipWith(Flux.fromIterable(factions)).concatMap(t -> {
                                        Contract c = t.getT1();
                                        c.setId(UUID.randomUUID());
                                        c.setCampaignId(saved.getId());
                                        c.setNew(true);
                                        c.setEmployerFactionId(t.getT2().getId());
                                        return contractRepository.save(c);
                                    });

                                    java.util.function.IntSupplier monthSupplier = trackManagementService.getMonthSupplier(configService.getTrackIntensityTable(), saved.getLengthInMonths(), saved.getTrackCount());
                                    return conFlux.thenMany(Flux.fromIterable(proposal.tracks()).index())
                                            .concatMap(t -> campaignTrackRepository.save(Objects.requireNonNull(CampaignTrack.builder()
                                            .id(UUID.randomUUID()).campaignId(saved.getId()).trackName(t.getT2().name()).complications(t.getT2().complication()).oppositionComplications(t.getT2().oppositionComplication())
                                            .attackerFactionId(trackManagementService.primaryIsAttacker(proposal.contracts().get(0).getMissionType(), t.getT2().name()) ? f1.getId() : f2.getId())
                                            .sequenceOrder(t.getT1().intValue()).monthIndex(monthSupplier.getAsInt()).isNew(true).build()
                                    )))
                                            .then(Mono.just(saved));
                                });
                    });
        })
                .transformDeferred(transactionalOperator::transactional)
                .doOnTerminate(() -> log.trace("[TRACE] Finished generateDoblessCampaign"));
    }

    public Flux<CampaignInvite> getCampaignInvites(@NonNull UUID campaignId) {
        log.trace("[TRACE] Starting getCampaignInvites: campaignId={}", campaignId);
        return campaignInviteRepository.findAllByCampaignId(campaignId).doOnTerminate(() -> log.trace("[TRACE] Finished getCampaignInvites"));
    }

    public Mono<CampaignInvite> createInvite(@NonNull UUID campaignId, String recipientName, String userId) {
        log.trace("[TRACE] Starting createInvite: campaignId={}, recipientName={}, userId={}", campaignId, recipientName, userId);
        return userService.resolveOrCreateUser(userId)
                .flatMap(user -> {
                    log.debug("[INVITE] Resolved user: id={}, externalId={}", user.getId(), user.getExternalId());
                    return campaignRepository.findById(campaignId)
                            .flatMap(camp -> {
                                String managerId = camp.getManagerId();
                                String userId_str = user.getId().toString();
                                log.debug("[INVITE] Comparing managerId={} with userId={}", managerId, userId_str);

                                if (managerId.equals(userId_str)) {
                                    return inviteService.generateInvite(campaignId, recipientName);
                                } else {
                                    log.warn("[INVITE] Access Denied: managerId {} does not match userId {}", managerId, userId_str);
                                    return Mono.error(new RuntimeException("Access Denied"));
                                }
                            });
                })
                .transformDeferred(transactionalOperator::transactional)
                .doOnTerminate(() -> log.trace("[TRACE] Finished createInvite"));
    }

    /**
     * Processes an invite-token-based campaign join. Verifies that the caller
     * actually owns {@code detachmentId} before assigning it to the campaign,
     * preventing BOLA/IDOR where an attacker could supply a victim's detachment ID.
     */
    public Mono<Boolean> joinCampaign(String token, @NonNull UUID detachmentId, String userId) {
        return detachmentService.verifyDetachmentOwnership(detachmentId, userId)
                .flatMap(__ -> inviteService.validateAndConsumeInvite(token)
                .flatMap(invite -> detachmentRepository.findById(detachmentId)
                .flatMap(det -> {
                    det.setNew(false);
                    det.setCampaignId(invite.getCampaignId());
                    return detachmentRepository.save(det).thenReturn(true);
                })))
                .transformDeferred(transactionalOperator::transactional);
    }

    /**
     * Automated join flow: generates a one-time token server-side, validates
     * it, and assigns the detachment to the campaign in a single operation.
     * This is used by authenticated users who browse and join campaigns
     * directly. Ownership of {@code detachmentId} is verified before any
     * state is mutated.
     *
     * @param campaignId   the campaign to join
     * @param detachmentId the detachment to deploy
     * @param userId       the authenticated user (used for ownership check and token naming)
     * @return true if the detachment was successfully assigned
     */
    public Mono<Boolean> joinCampaignAuto(@NonNull UUID campaignId, @NonNull UUID detachmentId, String userId) {
        log.trace("[TRACE] Starting joinCampaignAuto: campaignId={}, detachmentId={}, userId={}", campaignId, detachmentId, userId);
        return detachmentService.verifyDetachmentOwnership(detachmentId, userId)
                .flatMap(__ -> inviteService.autoGenerateJoinToken(campaignId, userId))
                .flatMap(invite -> {
                    String rawToken = invite.getToken();
                    log.debug("[AUTO-JOIN] Token generated, validating and joining...");
                    return inviteService.validateAndConsumeInvite(rawToken)
                            .flatMap(validatedInvite -> detachmentRepository.findById(detachmentId)
                            .flatMap(det -> {
                                det.setNew(false);
                                det.setCampaignId(validatedInvite.getCampaignId());
                                log.info("[AUTO-JOIN] Detachment {} assigned to campaign {} by user {}",
                                        detachmentId, validatedInvite.getCampaignId(), userId);
                                return detachmentRepository.save(det).thenReturn(true);
                            })
                            .switchIfEmpty(Mono.error(new RuntimeException("DETACHMENT NOT FOUND")))
                            );
                })
                .switchIfEmpty(Mono.error(new RuntimeException("UNABLE TO GENERATE JOIN TOKEN")))
                .transformDeferred(transactionalOperator::transactional);
    }

    public Mono<Boolean> deleteInvite(@NonNull UUID inviteId, String userId) {
        return userService.resolveOrCreateUser(userId).flatMap(user -> campaignInviteRepository.findById(inviteId)
                .flatMap(invite -> campaignRepository.findById(Objects.requireNonNull(invite.getCampaignId()))
                .flatMap(camp -> camp.getManagerId().equals(user.getId().toString())
                ? campaignInviteRepository.delete(invite).thenReturn(true)
                : Mono.error(new RuntimeException("Access Denied")))))
                .transformDeferred(transactionalOperator::transactional);
    }

    public Mono<Boolean> cancelAutoJoinToken(String token) {
        return inviteService.cancelAutoJoinToken(token);
    }

    public Mono<CampaignTrack> rerollTrack(@NonNull UUID trackId, String managerId) {
        return trackManagementService.rerollTrack(trackId, managerId, userService)
                .transformDeferred(transactionalOperator::transactional);
    }
}
