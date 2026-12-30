package com.campus.d.notifyaudit;

import static com.campus.d.notifyaudit.NotifyContracts.*;
import static com.campus.d.notifyaudit.NotifySql.*;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AccountDirectory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotifyService {
    private final NotifySql sql;
    private final ObjectMapper json;
    private final AccountDirectory accounts;
    private final List<NotificationRelevance> rules;

    NotifyService(NotifySql sql, ObjectMapper json, AccountDirectory accounts, List<NotificationRelevance> rules) {
        this.sql = sql;
        this.json = json;
        this.accounts = accounts;
        this.rules = rules;
    }

    // 内部调用方允许通知失败时，回滚到 JDBC 保存点，保留外层业务事务。
    @Transactional(propagation = Propagation.NESTED)
    public NotificationReceipt submitInSavepoint(Notification request) {
        return submit(request);
    }

    public record DeliveryResult(long receiver, LocalDateTime sentAt, String error) {}

    /** 仅供单接收人通知的业务模块按请求标识同步最终投递状态。 */
    public Map<String, DeliveryResult> deliveryResults(Source source, List<String> keys) {
        var results = new HashMap<String, DeliveryResult>();
        if (keys.isEmpty()) return results;
        sql.db().query("""
                SELECT request_key, receiver_id, sent_at, error_message FROM d_notification
                WHERE source_module=:source AND request_key IN (:keys) AND status IN ('SENT','FAILED')
                """, Map.of("source", source.name(), "keys", keys), rs -> {
            results.put(rs.getString("request_key"), new DeliveryResult(rs.getLong("receiver_id"),
                    rs.getObject("sent_at", LocalDateTime.class), rs.getString("error_message")));
        });
        return results;
    }

    @Transactional
    public NotificationReceipt submit(Notification request) {
        if (request.businessType() == Business.APPROVAL_RULE) throw invalid("审批规则仅支持审计");
        checkRoom(request.businessType(), request.roomId());
        var receivers = request.receiverIds().stream().distinct().sorted().toList();
        if (receivers.size() != request.receiverIds().size()) {
            throw invalid("接收人不可重复");
        }
        var p = business(request.sourceModule(), request.requestKey(), request.businessType(),
                request.businessId(), request.roomId(), request.departmentId());
        p.addValue("hash", hash(List.of(receivers, request.businessType(), request.businessId(),
                Objects.toString(request.roomId(), ""), Objects.toString(request.departmentId(), ""),
                request.notificationType(), request.content())));
        sql.db().update("""
                INSERT INTO d_notification_submission(source_module,request_key,request_hash)
                VALUES (:source,:key,:hash) ON DUPLICATE KEY UPDATE request_hash=request_hash
                """, p);
        String saved = sql.db().queryForObject("""
                SELECT request_hash FROM d_notification_submission
                WHERE source_module=:source AND request_key=:key FOR UPDATE
                """, p, String.class);
        if (!p.getValue("hash").equals(saved)) {
            throw conflict();
        }
        var ids = sql.db().queryForList("""
                SELECT id FROM d_notification WHERE source_module=:source AND request_key=:key
                ORDER BY id FOR UPDATE
                """, p, Long.class);
        if (!ids.isEmpty()) {
            return new NotificationReceipt(ids.get(0), ids);
        }
        for (long receiver : receivers) {
            if (accounts.find(receiver) == null) {
                throw invalid("接收用户不存在");
            }
            sql.db().update("""
                    INSERT INTO d_notification(request_key,source_module,business_type,business_id,receiver_id,
                        room_id,department_id,notification_type,channel,content,created_at,updated_at)
                    VALUES (:key,:source,:type,:business,:receiver,:room,:department,:notification,'EMAIL',:content,:now,:now)
                    """, p.addValue("receiver", receiver).addValue("notification", request.notificationType())
                    .addValue("content", request.content()).addValue("now", now()));
        }
        ids = sql.db().queryForList("""
                SELECT id FROM d_notification WHERE source_module=:source AND request_key=:key ORDER BY id
                """, p, Long.class);
        return new NotificationReceipt(ids.get(0), ids);
    }

    @Transactional
    public AuditWrite append(Audit request) {
        if (request.businessType() == Business.APPROVAL_RULE
                && (request.sourceModule() != Source.M2 || request.operatorId() == null)) {
            throw invalid("审批规则审计必须来自 M2 且包含操作人");
        }
        checkRoom(request.businessType(), request.roomId());
        if (request.result() == Result.SUCCESS && (request.businessId() == null || request.businessId().isBlank())
                || request.result() != Result.SUCCESS && request.afterStatus() != null
                && !Objects.equals(request.beforeStatus(), request.afterStatus())
                || (request.result() != Result.SUCCESS || List.of("CANCEL", "REJECT", "REASSIGN").contains(request.action()))
                && (request.detail() == null || request.detail().isBlank())) {
            throw invalid("审计业务对象、状态或说明不完整");
        }
        var occurred = local(request.occurredAt()).withNano(0);
        var p = business(request.sourceModule(), request.requestKey(), request.businessType(), request.businessId(),
                request.roomId(), request.departmentId())
                .addValue("operator", request.operatorId()).addValue("action", request.action())
                .addValue("before", request.beforeStatus()).addValue("after", request.afterStatus())
                .addValue("detail", request.detail()).addValue("result", request.result().name()).addValue("now", occurred);
        var generated = new GeneratedKeyHolder();
        try {
            sql.db().update("""
                    INSERT INTO d_audit_log(request_key,source_module,operator_id,business_type,business_id,room_id,
                        department_id,action,before_status,after_status,detail,result,created_at)
                    VALUES (:key,:source,:operator,:type,:business,:room,:department,:action,:before,:after,:detail,:result,:now)
                    """, p, generated, new String[]{"id"});
            return new AuditWrite(new AuditReceipt(generated.getKey().longValue()), true);
        } catch (DuplicateKeyException duplicate) {
            var row = sql.db().queryForMap("""
                    SELECT * FROM d_audit_log WHERE source_module=:source AND request_key=:key FOR UPDATE
                    """, p);
            var fields = Map.of("operator", "operator_id", "type", "business_type", "business", "business_id",
                    "room", "room_id", "department", "department_id", "action", "action",
                    "before", "before_status", "after", "after_status", "detail", "detail", "result", "result");
            Object time = row.get("created_at");
            if (time instanceof Timestamp timestamp) {
                time = timestamp.toLocalDateTime();
            }
            if (!occurred.equals(time) || fields.entrySet().stream()
                    .anyMatch(entry -> !Objects.equals(p.getValue(entry.getKey()), row.get(entry.getValue())))) {
                throw conflict();
            }
            return new AuditWrite(new AuditReceipt(id(row, "id")), false);
        }
    }

    @Transactional
    public RetryReceipt retry(CurrentUser actor, long notificationId, String key) {
        var scope = AdminScope.of(actor);
        var p = new MapSqlParameterSource("id", notificationId)
                .addValue("key", "notify-retry:" + actor.id() + ":" + key);
        var rows = sql.db().queryForList("SELECT * FROM d_notification WHERE id=:id FOR UPDATE", p);
        if (rows.isEmpty() || !scope.includes(nullableId(rows.get(0), "room_id"), nullableId(rows.get(0), "department_id"))) {
            throw ApiException.notFound("NOTIFICATION_NOT_FOUND", "通知不存在或超出权限范围");
        }
        var row = rows.get(0);
        var history = sql.db().queryForList("""
                SELECT business_id, detail FROM d_audit_log WHERE source_module='D' AND request_key=:key FOR UPDATE
                """, p);
        if (!history.isEmpty()) {
            if (!Long.toString(notificationId).equals(history.get(0).get("business_id"))) {
                throw conflict();
            }
            return new RetryReceipt(notificationId, Integer.parseInt((String) history.get(0).get("detail")));
        }
        Source source = Source.valueOf((String) row.get("source_module"));
        if (source != Source.M2 && source != Source.M3 || !"FAILED".equals(row.get("status"))
                || rules.stream().filter(rule -> rule.source() == source).noneMatch(rule ->
                    rule.stillNeeded((String) row.get("business_id"), (String) row.get("notification_type"), id(row, "receiver_id")))) {
            throw ApiException.conflict("NOTIFICATION_NOT_RETRYABLE", "通知当前不可重发");
        }
        int retryCount = ((Number) row.get("retry_count")).intValue() + 1;
        var time = now();
        sql.db().update("""
                UPDATE d_notification SET status='PENDING', error_message=NULL, retry_count=:retries,
                        last_retry_at=:now,last_retry_by=:actor,updated_at=:now WHERE id=:id
                """, p.addValue("retries", retryCount).addValue("now", time).addValue("actor", actor.id()));
        append(new Audit((String) p.getValue("key"), Source.D, Business.NOTIFICATION, Long.toString(notificationId),
                nullableId(row, "room_id"), nullableId(row, "department_id"), actor.id(), "NOTIFICATION_RETRY",
                "FAILED", "PENDING", Integer.toString(retryCount), Result.SUCCESS, stamp(time)));
        return new RetryReceipt(notificationId, retryCount);
    }

    private static MapSqlParameterSource business(Source source, String key, Business type, String business,
                                                   Long room, Long department) {
        return new MapSqlParameterSource("source", source.name()).addValue("key", key)
                .addValue("type", type.name()).addValue("business", business)
                .addValue("room", room).addValue("department", department);
    }

    private String hash(Object payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(json.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Cannot hash notification request", failure);
        }
    }

    private static void checkRoom(Business business, Long room) {
        if (List.of(Business.ROOM, Business.SEAT, Business.REPAIR_ORDER, Business.RESERVATION, Business.APPLICATION)
                .contains(business) && room == null) {
            throw invalid("空间相关事件必须提供空间 ID");
        }
    }

    static ApiException invalid(String message) {
        return ApiException.badRequest("INVALID_ARGUMENT", message);
    }

    static ApiException conflict() {
        return ApiException.conflict("IDEMPOTENCY_CONFLICT", "同一请求标识已用于其他内容");
    }

    static long id(Map<String, Object> row, String field) {
        return ((Number) row.get(field)).longValue();
    }

    static Long nullableId(Map<String, Object> row, String field) {
        return row.get(field) == null ? null : id(row, field);
    }
}
