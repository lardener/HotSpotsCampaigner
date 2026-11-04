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

import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;

import com.hotspotscamp.entity.Detachment;
import com.hotspotscamp.entity.MercenaryCommand;
import com.hotspotscamp.repository.DetachmentRepository;
import com.hotspotscamp.repository.MercenaryCommandRepository;
import com.hotspotscamp.util.SqlUtils;

import lombok.NonNull;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

@Service
public class DetachmentService {

    private static final Logger log = LoggerFactory.getLogger(DetachmentService.class);

    private final DetachmentRepository detachmentRepository;
    private final MercenaryCommandRepository commandRepository;
    private final UserService userService;
    private final DatabaseClient databaseClient;
    private final Sinks.Many<MercenaryCommand> commandSink;
    private final TransactionalOperator transactionalOperator;

    public DetachmentService(
            DetachmentRepository detachmentRepository,
            MercenaryCommandRepository commandRepository,
            UserService userService,
            DatabaseClient databaseClient,
            Sinks.Many<MercenaryCommand> commandSink,
            TransactionalOperator transactionalOperator) {
        this.detachmentRepository = detachmentRepository;
        this.commandRepository = commandRepository;
        this.userService = userService;
        this.databaseClient = databaseClient;
        this.commandSink = commandSink;
        this.transactionalOperator = transactionalOperator;
    }

    /**
     * Creates a new detachment for a command assigned to a specific campaign
     * theater.
     */
    public Mono<Detachment> createDetachment(@NonNull UUID commandId, UUID campaignId, String name, String userId) {
        log.trace("[TRACE] Starting createDetachment: command={}, campaign={}", commandId, campaignId);
        return commandRepository.findById(commandId)
                .flatMap(cmd -> userService.resolveOrCreateUser(userId).<Detachment>flatMap(user -> {
            if (!cmd.getOwnerId().equals(user.getId().toString())) {
                return Mono.<Detachment>error(new RuntimeException("Access Denied"));
            }
            Detachment det = new Detachment();
            det.setId(UUID.randomUUID());
            det.setMercenaryCommandId(commandId);
            det.setCampaignId(campaignId);
            det.setName(name);
            return detachmentRepository.save(det)
                    .onErrorResume(DuplicateKeyException.class, e -> detachmentRepository.findById(Objects.requireNonNull(det.getId())));
        }))
                .transformDeferred(transactionalOperator::transactional)
                .doOnTerminate(() -> log.trace("[TRACE] Finished createDetachment"));
    }

    /**
     * Deletes a detachment and returns all assets to the command pool.
     */
    public Mono<Void> deleteDetachment(@NonNull UUID detachmentId, String userId) {
        log.trace("[TRACE] Starting deleteDetachment: id={}", detachmentId);
        return detachmentRepository.findById(detachmentId)
                .switchIfEmpty(Mono.<Detachment>error(new RuntimeException("Detachment not found: " + detachmentId)))
                .<Void>flatMap(detachment -> {
                    UUID commandId = detachment.getMercenaryCommandId();
                    return isAuthorizedForCommand(commandId, userId)
                            .<Void>flatMap(isAuthorized -> {
                                if (!isAuthorized) {
                                    return Mono.<Void>error(new RuntimeException("Access Denied: You are not authorized to delete this detachment."));
                                }
                                return Mono.when(
                                        SqlUtils.bindUuid(databaseClient.sql("UPDATE combat_units SET detachment_id = NULL WHERE detachment_id = :id"), "id", detachmentId).then(),
                                        SqlUtils.bindUuid(databaseClient.sql("UPDATE pilots SET detachment_id = NULL WHERE detachment_id = :id"), "id", detachmentId).then(),
                                        SqlUtils.bindUuid(databaseClient.sql("UPDATE ledger_entries SET detachment_id = NULL WHERE detachment_id = :id"), "id", detachmentId).then(),
                                        detachmentRepository.deleteById(detachmentId)
                                ).then(syncTotalSupportPoints(commandId)
                                        .onErrorResume(syncErr -> {
                                            log.warn("[WARN] Post-delete sync failed for command {}: {}", commandId, syncErr.getMessage());
                                            return Mono.empty();
                                        })).then();
                            });
                })
                .transformDeferred(transactionalOperator::transactional)
                .doOnTerminate(() -> log.trace("[TRACE] Finished deleteDetachment"));
    }

    /**
     * Calculates the campaign rating for a detachment by summing its ledger
     * entries.
     */
    public Mono<Integer> getDetachmentRating(@NonNull UUID detachmentId, UUID campaignId) {
        log.trace("[TRACE] Starting getDetachmentRating: id={}, campaignId={}", detachmentId, campaignId);
        if (campaignId == null) {
            return Mono.just(0); // Return 0 rating if no campaign is associated
        }

        String sql = "SELECT COALESCE(SUM(amount), 0) as total FROM ledger_entries "
                + "WHERE detachment_id = :id AND campaign_id = :campaignId";
        var spec = SqlUtils.bindUuid(databaseClient.sql(sql), "id", detachmentId);
        spec = SqlUtils.bindUuid(spec, "campaignId", campaignId);
        return spec.map((row, metadata) -> row.get("total", Number.class))
                .one()
                .map(total -> total != null ? total.intValue() : 0)
                .doOnTerminate(() -> log.trace("[TRACE] Finished getDetachmentRating"));
    }

    /**
     * Fetches all detachments belonging to a specific mercenary command.
     */
    public Flux<Detachment> getDetachmentsByCommandId(@NonNull UUID commandId) {
        log.trace("[TRACE] Starting getDetachmentsByCommandId: id={}", commandId);
        return detachmentRepository.findAllByMercenaryCommandId(commandId)
                .doOnTerminate(() -> log.trace("[TRACE] Finished getDetachmentsByCommandId"));
    }

    /**
     * Recalculates and updates the Command's total Support Points (SP) by
     * summing all ledger entries across all its detachments.
     */
    public Mono<MercenaryCommand> syncTotalSupportPoints(@NonNull UUID commandId) {
        log.trace("[TRACE] Starting syncTotalSupportPoints: commandId={}", commandId);
        String sql = "SELECT COALESCE(SUM(amount), 0) as total FROM ledger_entries "
                + "WHERE command_id = :id";

        return SqlUtils.bindUuid(databaseClient.sql(sql), "id", commandId)
                .map((row, metadata) -> row.get("total", Number.class))
                .one()
                .map(total -> total != null ? total.intValue() : 0)
                .flatMap(totalSp -> commandRepository.findById(commandId)
                .flatMap(command -> {
                    command.setTotalSupportPoints(totalSp);
                    command.setNew(false);
                    return commandRepository.save(command)
                            .onErrorResume(DuplicateKeyException.class, e -> commandRepository.findById(commandId))
                            .switchIfEmpty(Mono.fromRunnable(()
                                    -> log.warn("[WARN] syncTotalSupportPoints: save returned empty for command {}", commandId)))
                            .doOnNext(commandSink::tryEmitNext);
                }))
                .transformDeferred(transactionalOperator::transactional)
                .doOnTerminate(() -> log.trace("[TRACE] Finished syncTotalSupportPoints"));
    }

    /**
     * Checks if the user is authorized to perform operations on the command.
     */
    public Mono<Boolean> isAuthorizedForCommand(@NonNull UUID commandId, String userId) {
        return userService.resolveOrCreateUser(userId)
                .flatMap(user -> commandRepository.findById(commandId)
                .map(cmd -> cmd.getOwnerId().equals(user.getId().toString()))
                .defaultIfEmpty(false));
    }

    /**
     * Verifies that the requesting user owns the mercenary command that owns the
     * given detachment. Used to prevent BOLA/IDOR in campaign join flows where
     * callers supply an arbitrary {@code detachmentId}.
     *
     * @return {@code Mono<true>} when ownership is confirmed, or
     *         {@code Mono.error} with {@link RuntimeException("Access Denied")} otherwise.
     */
    public Mono<Boolean> verifyDetachmentOwnership(@NonNull UUID detachmentId, String userId) {
        log.trace("[TRACE] Verifying detachment ownership: detachmentId={}, userId={}", detachmentId, userId);
        return userService.resolveOrCreateUser(userId)
                .switchIfEmpty(Mono.error(new RuntimeException("Access Denied: User not found.")))
                .flatMap(user -> detachmentRepository.findById(detachmentId)
                .switchIfEmpty(Mono.error(new RuntimeException("Access Denied: Detachment not found.")))
                .flatMap(det -> commandRepository.findById(det.getMercenaryCommandId())
                .switchIfEmpty(Mono.error(new RuntimeException("Access Denied: Command not found.")))
                .map(cmd -> {
                    if (!cmd.getOwnerId().equals(user.getId().toString())) {
                        throw new RuntimeException("Access Denied: You do not own this detachment.");
                    }
                    return true;
                })));
    }
}
