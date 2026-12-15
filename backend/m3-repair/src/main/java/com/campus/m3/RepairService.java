package com.campus.m3;

import static com.campus.m3.RepairContracts.*;
import static com.campus.m3.RepairStore.*;

import com.campus.common.exception.ApiException;
import com.campus.d.notifyaudit.AdminScope;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AccountDirectory;
import com.campus.d.space.RepairSpaceDirectory;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RepairService {
    private final RepairStore store;
    private final RepairEvents events;
    private final RepairAttachments attachments;
    private final SecretKeySpec contactKey;
    private final SecureRandom random = new SecureRandom();

    RepairService(RepairStore store, RepairEvents events, RepairAttachments attachments,
                  @Value("${app.repair.contact-key:${security.jwt.secret}}") String secret) {
        this.store = store;
        this.events = events;
        this.attachments = attachments;
        this.contactKey = new SecretKeySpec(sha256("m3-contact:" + secret), "AES");
    }

    @Transactional
    Map<String, Object> report(CurrentUser actor, Report input) {
        var room = store.spaces().room(input.roomId());
        if (room == null || "RETIRED".equals(room.status())
                || input.seatId() != null && store.spaces().seats(input.roomId()).stream()
                    .noneMatch(seat -> seat.id() == input.seatId())) {
            throw ApiException.badRequest("REPAIR_LOCATION_INVALID", "空间或座位无效");
        }
        var now = now();
        var key = new GeneratedKeyHolder();
        String orderNo = "WO-" + UUID.randomUUID().toString().replace("-", "").substring(0, 24).toUpperCase(java.util.Locale.ROOT);
        String hash = hash(events.encode(input));
        var params = new MapSqlParameterSource("reporter", actor.id()).addValue("orderNo", orderNo)
                .addValue("room", input.roomId()).addValue("seat", input.seatId()).addValue("title", input.title().trim())
                .addValue("category", input.category().name()).addValue("location", input.locationDetail().trim())
                .addValue("description", input.description().trim()).addValue("cipher", encrypt(input.contact()))
                .addValue("request", input.requestId()).addValue("hash", hash).addValue("now", now)
                .addValue("deadline", now.plusMinutes(1440));
        try {
            store.db().update("""
                    INSERT INTO m3_repair_order(order_no,reporter_id,room_id,seat_id,title,category,location_detail,
                        description,contact_cipher,status,acceptor_id,phase,phase_started_at,deadline_at,policy_version,
                        request_id,request_hash,resource_status,created_at,updated_at)
                    VALUES (:orderNo,:reporter,:room,:seat,:title,:category,:location,:description,:cipher,
                        'PENDING_DISPATCH',:reporter,'DISPATCH',:now,:deadline,'DEFAULT',:request,:hash,'NONE',:now,:now)
                    """, params, key, new String[]{"id"});
        } catch (DuplicateKeyException duplicate) {
            var previous = store.db().queryForMap("""
                    SELECT id,request_hash FROM m3_repair_order WHERE reporter_id=:reporter AND request_id=:request FOR UPDATE
                    """, params);
            if (!hash.equals(previous.get("request_hash"))) {
                throw ApiException.conflict("IDEMPOTENCY_CONFLICT", "报修请求标识已用于其他内容");
            }
            return store.view(store.order(((Number) previous.get("id")).longValue(), false), true);
        }
        var order = store.order(key.getKey().longValue(), false);
        attachments.bind(order.id(), actor.id(), Stage.REPORT, input.attachmentIds(), now);
        events.record(null, order, actor.id(), "CREATE", "提交报修", admins(order.roomId()), now);
        return store.view(order, true);
    }

    @Transactional
    Map<String, Object> assign(CurrentUser actor, long id, Assign input) {
        var order = store.order(id, true);
        requireManager(actor, order);
        requireStatus(order, Status.PENDING_DISPATCH, Status.ASSIGNED, Status.PROCESSING);
        if (!store.accounts().roles(input.workerId()).stream().anyMatch(role ->
                "MAINTENANCE_WORKER".equals(role.getRoleCode()))) {
            throw ApiException.badRequest("WORKER_INVALID", "人员没有维修角色");
        }
        if (input.workerId() == order.acceptorId() || Objects.equals(order.assigneeId(), input.workerId())) {
            throw ApiException.conflict("REPAIR_ACTOR_CONFLICT", "维修负责人不能是验收人，也不能重复派给当前负责人");
        }
        boolean initial = order.status() == Status.PENDING_DISPATCH;
        LocalDateTime now = now();
        return change(actor.id(), order, initial ? Status.ASSIGNED : order.status(), input.workerId(), order.acceptorId(),
                initial ? "REPAIR" : order.phase(), initial, order.resourceStatus(), order.revision(),
                initial ? "ASSIGN" : "REASSIGN", input.note(), ids(input.workerId(), order.assigneeId()), now);
    }

    @Transactional
    Map<String, Object> start(CurrentUser actor, long id) {
        var order = store.order(id, true);
        requireWorker(actor, order);
        requireStatus(order, Status.ASSIGNED);
        var now = now();
        var result = change(actor.id(), order, Status.STARTING, order.assigneeId(), order.acceptorId(), "REPAIR",
                false, "BLOCK_PENDING", order.revision() + 1, "START_REQUEST", "请求下架维修空间", List.of(), now);
        queueResource(order, true, now);
        return result;
    }

    @Transactional
    Map<String, Object> progress(CurrentUser actor, long id, Note note) {
        var order = store.order(id, true);
        requireWorker(actor, order);
        requireStatus(order, Status.PROCESSING);
        return change(actor.id(), order, order.status(), order.assigneeId(), order.acceptorId(), order.phase(),
                false, order.resourceStatus(), order.revision(), "PROGRESS", note.note(), List.of(), now());
    }

    @Transactional
    Map<String, Object> complete(CurrentUser actor, long id, Completion input) {
        var order = store.order(id, true);
        requireWorker(actor, order);
        requireStatus(order, Status.PROCESSING);
        var now = now();
        attachments.bind(id, actor.id(), Stage.RESULT, input.attachmentIds(), now);
        return change(actor.id(), order, Status.PENDING_ACCEPTANCE, order.assigneeId(), order.acceptorId(), "ACCEPTANCE",
                true, order.resourceStatus(), order.revision(), "SUBMIT_RESULT", input.result(), ids(order.acceptorId()), now);
    }

    @Transactional
    Map<String, Object> accept(CurrentUser actor, long id, Acceptance input) {
        var order = store.order(id, true);
        if (actor.id() != order.acceptorId() || actor.id().equals(order.assigneeId())
                || actor.id() != order.reporterId() && !store.manages(actor, order.roomId())) {
            throw ApiException.forbidden();
        }
        requireStatus(order, Status.PENDING_ACCEPTANCE);
        var now = now();
        if (input.passed()) {
            var result = change(actor.id(), order, Status.COMPLETED, order.assigneeId(), order.acceptorId(), null, false,
                    "RELEASE_PENDING", order.revision() + 1, "ACCEPT",
                    input.note() == null || input.note().isBlank() ? "验收通过" : input.note(), ids(order.reporterId()), now);
            queueResource(order, false, now);
            return result;
        }
        if (input.note() == null || input.note().isBlank()) {
            throw ApiException.validation("note", "请填写返修原因");
        }
        return change(actor.id(), order, Status.PROCESSING, order.assigneeId(), order.acceptorId(), "REPAIR",
                true, order.resourceStatus(), order.revision(), "REWORK", input.note(), ids(order.assigneeId()), now);
    }

    @Transactional
    Map<String, Object> designate(CurrentUser actor, long id, Acceptor input) {
        var order = store.order(id, true);
        requireManager(actor, order);
        requireStatus(order, Status.PENDING_DISPATCH, Status.ASSIGNED, Status.STARTING, Status.PROCESSING, Status.PENDING_ACCEPTANCE);
        var target = new CurrentUser(input.acceptorId(), "", store.accounts().roles(input.acceptorId()));
        if (Objects.equals(order.assigneeId(), input.acceptorId())
                || (input.acceptorId() != order.reporterId() && !store.manages(target, order.roomId()))) {
            throw ApiException.badRequest("ACCEPTOR_INVALID", "验收人须为报修人或有权限的管理员，且不能是维修负责人");
        }
        return change(actor.id(), order, order.status(), order.assigneeId(), input.acceptorId(), order.phase(), false,
                order.resourceStatus(), order.revision(), "CHANGE_ACCEPTOR", input.reason(), ids(input.acceptorId()), now());
    }

    @Transactional
    Map<String, Object> cancel(CurrentUser actor, long id, Cancellation input) {
        var order = store.order(id, true);
        if (actor.id() != order.reporterId()) {
            requireManager(actor, order);
        }
        requireStatus(order, Status.PENDING_DISPATCH, Status.ASSIGNED);
        return change(actor.id(), order, Status.CANCELLED, order.assigneeId(), order.acceptorId(), null,
                false, order.resourceStatus(), order.revision(), "CANCEL", input.reason(),
                ids(order.reporterId(), order.assigneeId()), now());
    }

    @Transactional
    Map<String, Object> evaluate(CurrentUser actor, long id, Evaluation input) {
        var order = store.order(id, true);
        if (actor.id() != order.reporterId()) {
            throw ApiException.forbidden();
        }
        requireStatus(order, Status.COMPLETED);
        var now = now();
        try {
            store.db().update("""
                    INSERT INTO m3_repair_evaluation(order_id,reporter_id,score,comment,created_at)
                    VALUES (:id,:reporter,:score,:comment,:now)
                    """, new MapSqlParameterSource("id", id).addValue("reporter", actor.id())
                    .addValue("score", input.score()).addValue("comment", input.comment()).addValue("now", now));
        } catch (DuplicateKeyException duplicate) {
            throw ApiException.conflict("REPAIR_ALREADY_EVALUATED", "该工单已评价");
        }
        events.publishAudit(order, order, actor.id(), "EVALUATE", UUID.randomUUID().toString(), now);
        return store.view(order, true);
    }

    Map<String, Object> change(Long actor, Order before, Status status, Long worker, long acceptor, String phase,
                               boolean newPhase, String resource, long revision, String action, String detail,
                               List<Long> recipients, LocalDateTime now) {
        int duration = "REPAIR".equals(phase) ? before.repairMinutes() : before.acceptanceMinutes();
        var deadline = phase == null ? null : newPhase ? now.plusMinutes(duration) : before.deadline();
        int changed = store.db().update("""
                UPDATE m3_repair_order SET status=:status,assignee_id=:worker,acceptor_id=:acceptor,
                    phase=:phase,phase_seq=:seq,phase_started_at=:phaseStart,deadline_at=:deadline,
                    resource_revision=:revision,resource_status=:resource,version=version+1,updated_at=:now,
                    started_at=CASE WHEN :action='START' THEN COALESCE(started_at,:now) ELSE started_at END,
                    submitted_at=CASE WHEN :action='SUBMIT_RESULT' THEN :now ELSE submitted_at END,
                    completed_at=CASE WHEN :action='ACCEPT' THEN :now ELSE completed_at END,
                    cancelled_at=CASE WHEN :action='CANCEL' THEN :now ELSE cancelled_at END,
                    cancelled_by=CASE WHEN :action='CANCEL' THEN :actor ELSE cancelled_by END,
                    cancel_reason=CASE WHEN :action='CANCEL' THEN :detail ELSE cancel_reason END
                WHERE id=:id AND version=:version AND status=:previous
                """, new MapSqlParameterSource("id", before.id()).addValue("status", status.name())
                .addValue("worker", worker).addValue("acceptor", acceptor).addValue("phase", phase)
                .addValue("seq", before.phaseSeq() + (newPhase ? 1 : 0))
                .addValue("phaseStart", newPhase ? now : before.phaseStarted()).addValue("deadline", deadline)
                .addValue("revision", revision).addValue("resource", resource).addValue("now", now)
                .addValue("action", action).addValue("actor", actor).addValue("detail", detail)
                .addValue("version", before.version()).addValue("previous", before.status().name()));
        if (changed == 0) {
            throw ApiException.conflict("REPAIR_STATE_CONFLICT", "工单已变更，请刷新后重试");
        }
        var after = store.order(before.id(), false);
        events.record(before, after, actor, action, detail, recipients, now);
        return store.view(after, true);
    }

    private void queueResource(Order order, boolean block, LocalDateTime now) {
        long version = order.revision() + 1;
        String key = "M3:" + order.id() + ":" + version;
        String action = block ? "BLOCK" : "RELEASE";
        String payload = events.encode(Map.of("orderId", order.id(), "roomId", order.roomId(),
                "version", version, "action", action, "effectiveAt", now.toString(), "traceId", key));
        store.db().update("""
                INSERT INTO m3_resource_sync(order_id,resource_revision,desired_state,room_id,effective_at,
                    idempotency_key,request_hash,payload,trace_id,created_at,updated_at)
                VALUES (:order,:version,:action,:room,:now,:key,:hash,:payload,:key,:now,:now)
                """, Map.of("order", order.id(), "version", version, "action", action, "room", order.roomId(),
                "now", now, "key", key, "hash", hash(payload), "payload", payload));
    }

    List<Long> admins(long roomId) {
        var room = store.spaces().room(roomId);
        var department = room == null ? null : room.departmentId();
        return java.util.stream.Stream.concat(store.accounts().withRole("OPERATION_ADMIN").stream(),
                        store.accounts().withRole("SUPER_ADMIN").stream())
                .map(AccountDirectory.Account::id).distinct()
                .filter(id -> AdminScope.of(new CurrentUser(id, "", store.accounts().roles(id))).includes(roomId, department))
                .toList();
    }

    private void requireManager(CurrentUser actor, Order order) {
        if (!store.manages(actor, order.roomId())) {
            throw ApiException.forbidden();
        }
    }

    private static void requireWorker(CurrentUser actor, Order order) {
        if (!actor.hasRole("MAINTENANCE_WORKER") || !actor.id().equals(order.assigneeId())) {
            throw ApiException.forbidden();
        }
    }

    static void requireStatus(Order order, Status... allowed) {
        if (!Arrays.asList(allowed).contains(order.status())) {
            throw ApiException.conflict("REPAIR_STATE_CONFLICT", "当前工单状态不允许此操作");
        }
    }

    static List<Long> ids(Long... ids) {
        return Arrays.stream(ids).filter(Objects::nonNull).distinct().toList();
    }

    Map<String, Object> detail(CurrentUser actor, long id) {
        var order = store.order(id, false);
        store.requireRead(actor, order);
        var view = store.view(order, true);
        if (store.canHandle(actor, order)) {
            String value = store.db().queryForObject("SELECT contact_cipher FROM m3_repair_order WHERE id=:id",
                    Map.of("id", id), String.class);
            var parts = value.split("\\.", 2);
            var decoder = Base64.getDecoder();
            try {
                var cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, contactKey, new GCMParameterSpec(128, decoder.decode(parts[0])));
                view.put("contact", new String(cipher.doFinal(decoder.decode(parts[1])), StandardCharsets.UTF_8));
            } catch (GeneralSecurityException | IllegalArgumentException | IndexOutOfBoundsException failure) {
                // A key rotation or a legacy ciphertext must not prevent the repair from being processed.
                org.slf4j.LoggerFactory.getLogger(RepairService.class).warn("Contact unavailable for repair {}", id);
            }
        }
        return view;
    }

    private String encrypt(String contact) {
        try {
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, contactKey, new GCMParameterSpec(128, nonce));
            byte[] encrypted = cipher.doFinal(contact.getBytes(StandardCharsets.UTF_8));
            var encoder = Base64.getEncoder();
            return encoder.encodeToString(nonce) + "." + encoder.encodeToString(encrypted);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Cannot protect repair contact", exception);
        }
    }

    static String hash(String value) {
        return HexFormat.of().formatHex(sha256(value));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
