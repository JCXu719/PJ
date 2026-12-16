package com.campus.m3;

import static com.campus.d.notifyaudit.NotifyContracts.*;
import static com.campus.m3.RepairContracts.Status;
import static com.campus.m3.RepairStore.*;

import com.campus.common.exception.ApiException;
import com.campus.d.notifyaudit.NotifyService;
import com.campus.m1.MaintenanceConstraint;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class RepairJobs {
    private static final Logger LOG = LoggerFactory.getLogger(RepairJobs.class);
    private static final int[] BACKOFF = {1, 2, 4, 8, 16};

    private final RepairStore store;
    private final RepairEvents events;
    private final RepairService service;
    private final MaintenanceConstraint constraints;
    private final NotifyService notify;
    private final TransactionTemplate tx;

    RepairJobs(RepairStore store, RepairEvents events, RepairService service, MaintenanceConstraint constraints,
               NotifyService notify, TransactionTemplate tx) {
        this.store = store;
        this.events = events;
        this.service = service;
        this.constraints = constraints;
        this.notify = notify;
        this.tx = tx;
    }

    @Scheduled(fixedDelayString = "${app.repair.poll-ms:3000}")
    void synchronize() {
        runPending("m3_resource_sync", this::sync);
        runPending("m3_event_outbox", this::publish);
    }

    private void runPending(String table, java.util.function.Consumer<Map<String, Object>> action) {
        var ids = store.db().queryForList("SELECT id FROM " + table
                + " WHERE status='PENDING' AND (next_retry_at IS NULL OR next_retry_at<=:now) ORDER BY id LIMIT 20",
                Map.of("now", now()), Long.class);
        for (long id : ids) {
            try {
                tx.executeWithoutResult(status -> {
                    var rows = store.db().queryForList("SELECT * FROM " + table
                            + " WHERE id=:id AND status='PENDING' AND (next_retry_at IS NULL OR next_retry_at<=:now)"
                            + " FOR UPDATE SKIP LOCKED", Map.of("id", id, "now", now()));
                    if (!rows.isEmpty()) {
                        action.accept(rows.get(0));
                    }
                });
            } catch (RuntimeException failure) {
                Throwable cause = org.springframework.core.NestedExceptionUtils.getMostSpecificCause(failure);
                if (cause instanceof java.sql.SQLException sqlError) {
                    var match = java.util.regex.Pattern.compile("(?:constraint|[Cc]olumn) '([a-zA-Z0-9_]+)'")
                            .matcher(sqlError.getMessage());
                    LOG.warn("Repair job {} {} failed (SQLSTATE {}, code {}, constraint or column {})",
                            table, id, sqlError.getSQLState(), sqlError.getErrorCode(), match.find() ? match.group(1) : "-");
                } else {
                    LOG.warn("Repair job {} {} failed ({})", table, id, failure.getClass().getSimpleName());
                }
                tx.executeWithoutResult(status -> defer(table, id));
            }
        }
    }

    private void defer(String table, long id) {
        var rows = store.db().queryForList("SELECT * FROM " + table + " WHERE id=:id AND status='PENDING' FOR UPDATE",
                Map.of("id", id));
        if (rows.isEmpty()) {
            return;
        }
        var row = rows.get(0);
        int attempts = ((Number) row.get("retry_count")).intValue();
        var now = now();
        boolean failed = attempts >= BACKOFF.length;
        String error = "m3_resource_sync".equals(table) ? "维修资源同步未确认" : "D 公共层尚未确认接收";
        store.db().update("UPDATE " + table
                        + " SET retry_count=:count,status=:status,next_retry_at=:next,last_error=:error,updated_at=:now WHERE id=:id",
                new MapSqlParameterSource("id", id).addValue("count", failed ? attempts : attempts + 1)
                        .addValue("status", failed ? "FAILED" : "PENDING")
                        .addValue("next", failed ? null : now.plusMinutes(BACKOFF[attempts]))
                        .addValue("error", error).addValue("now", now));
        if (failed && "m3_resource_sync".equals(table)) {
            var order = store.order(number(row, "order_id"), true);
            if (order.revision() == number(row, "resource_revision")) {
                service.change(null, order, order.status(), order.assigneeId(), order.acceptorId(), order.phase(),
                        false, "FAILED", order.revision(), "RESOURCE_SYNC", error, service.admins(order.roomId()), now);
            }
        }
    }

    private void sync(Map<String, Object> job) {
        var order = store.order(number(job, "order_id"), true);
        long revision = number(job, "resource_revision");
        long id = number(job, "id");
        var now = now();
        if (order.revision() != revision) {
            store.db().update("UPDATE m3_resource_sync SET status='OBSOLETE',updated_at=:now WHERE id=:id",
                    Map.of("id", id, "now", now));
            return;
        }
        boolean block = "BLOCK".equals(job.get("desired_state"));
        var confirmation = constraints.apply(order.id(), order.roomId(), revision, block, now);
        if (confirmation.version() != revision || !(block ? "ACTIVE" : "RELEASED").equals(confirmation.status())) {
            throw ApiException.conflict("REPAIR_RESOURCE_CONFLICT", "M1 未确认本次维修限制操作");
        }
        store.db().update("""
                UPDATE m3_resource_sync SET status='SUCCEEDED', remote_reference=:ref, remote_version=:version,
                    confirmed_at=:now,next_retry_at=NULL,last_error=NULL,updated_at=:now WHERE id=:id
                """, Map.of("id", id, "ref", Long.toString(confirmation.id()), "version", revision, "now", now));
        service.change(null, order, block ? Status.PROCESSING : order.status(), order.assigneeId(), order.acceptorId(),
                order.phase(), false, block ? "BLOCKED" : "RELEASED", revision,
                block ? "START" : "RESOURCE_SYNC", block ? "已确认维修下架" : "已确认解除本工单限制", List.of(), now);
    }

    private void publish(Map<String, Object> job) {
        String payload = (String) job.get("payload");
        long receipt = "AUDIT".equals(job.get("target_service"))
                ? notify.append(events.decode(payload, Audit.class)).receipt().receiptId()
                : notify.submit(events.decode(payload, Notification.class)).receiptId();
        store.db().update("""
                UPDATE m3_event_outbox SET status='ACCEPTED', receipt_id=:receipt,next_retry_at=NULL,
                    last_error=NULL,updated_at=:now WHERE id=:id
                """, Map.of("id", number(job, "id"), "receipt", receipt, "now", now()));
    }

    @Scheduled(fixedDelayString = "${app.repair.escalation-ms:60000}")
    void escalate() {
        var orders = store.db().queryForList("""
                SELECT o.id FROM m3_repair_order o WHERE o.deadline_at<=:now
                    AND NOT EXISTS(SELECT 1 FROM m3_repair_escalation e WHERE e.order_id=o.id AND e.phase_seq=o.phase_seq)
                ORDER BY o.deadline_at,o.id LIMIT 100
                """, Map.of("now", now()), Long.class);
        for (long id : orders) {
            tx.executeWithoutResult(status -> escalateOne(id));
        }
    }

    private void escalateOne(long id) {
        var order = store.order(id, true);
        var now = now();
        if (order.deadline() == null || order.deadline().isAfter(now)) {
            return;
        }
        if (Boolean.TRUE.equals(store.db().queryForObject("""
                SELECT EXISTS(SELECT 1 FROM m3_repair_escalation WHERE order_id=:id AND phase_seq=:seq)
                """, Map.of("id", id, "seq", order.phaseSeq()), Boolean.class))) {
            return;
        }
        var recipients = service.admins(order.roomId());
        if (recipients.isEmpty()) {
            LOG.warn("No authorized escalation recipient for repair {}", id);
            return;
        }
        String reason = "工单 " + order.phase() + " 阶段已超时";
        String change = events.record(order, order, null, "ESCALATE", reason, recipients, now);
        store.db().update("""
                INSERT INTO m3_repair_escalation(order_id,phase,phase_seq,deadline_snapshot,recipient_ids,
                    reason,business_change_id,created_at)
                VALUES (:id,:phase,:seq,:deadline,:recipients,:reason,:change,:now)
                """, Map.of("id", id, "phase", order.phase(), "seq", order.phaseSeq(), "deadline", order.deadline(),
                "recipients", events.encode(recipients), "reason", reason, "change", change, "now", now));
    }

    private static long number(Map<String, Object> row, String field) {
        return ((Number) row.get(field)).longValue();
    }
}
