package com.campus.m3;

import static com.campus.d.notifyaudit.NotifyContracts.*;
import static com.campus.m3.RepairStore.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Component;

@Component
class RepairEvents {
    private final RepairStore store;
    private final ObjectMapper json;

    RepairEvents(RepairStore store, ObjectMapper json) {
        this.store = store;
        this.json = json;
    }

    String record(Order before, Order after, Long operator, String action, String detail,
                  Collection<Long> recipients, LocalDateTime now) {
        String change = UUID.randomUUID().toString();
        var params = new MapSqlParameterSource("order", after.id()).addValue("change", change)
                .addValue("kind", operator == null ? "SYSTEM" : "USER").addValue("operator", operator)
                .addValue("action", action).addValue("from", before == null ? null : before.status().name())
                .addValue("to", after.status().name()).addValue("beforeWorker", before == null ? null : before.assigneeId())
                .addValue("worker", after.assigneeId()).addValue("phase", after.phaseSeq())
                .addValue("version", after.version()).addValue("detail", detail).addValue("now", now);
        store.db().update("""
                INSERT INTO m3_repair_log(order_id,business_change_id,operator_type,operator_id,action,
                    from_status,to_status,from_assignee_id,to_assignee_id,phase_seq,business_version,detail,trace_id,created_at)
                VALUES (:order,:change,:kind,:operator,:action,:from,:to,:beforeWorker,:worker,:phase,:version,:detail,:change,:now)
                """, params);
        publishAudit(before, after, operator, action, change, now);
        var targets = recipients.stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        if (!targets.isEmpty()) {
            String event = UUID.randomUUID().toString();
            var room = store.spaces().room(after.roomId());
            var message = new Notification(event, Source.M3, Business.REPAIR_ORDER, Long.toString(after.id()),
                    after.roomId(), room == null ? null : room.departmentId(), targets, action,
                    "维修工单 " + after.orderNo() + " 有进展，请登录平台查看。");
            enqueue(after, change, event, action, "NOTIFICATION", message, now);
        }
        return change;
    }

    void publishAudit(Order before, Order after, Long operator, String action, String change, LocalDateTime now) {
        String event = UUID.randomUUID().toString();
        var room = store.spaces().room(after.roomId());
        String detail = switch (action) {
            case "CANCEL", "REASSIGN", "REWORK", "CHANGE_ACCEPTOR" -> "处理原因保存在授权查看的工单时间线。";
            case "ESCALATE" -> "系统定时任务处理阶段超时。";
            case "START", "RESOURCE_SYNC" -> "系统完成维修资源同步。";
            default -> null;
        };
        var audit = new Audit(event, Source.M3, Business.REPAIR_ORDER, Long.toString(after.id()), after.roomId(),
                room == null ? null : room.departmentId(), operator, action, before == null ? null : before.status().name(),
                after.status().name(), detail, Result.SUCCESS, now.atZone(ZONE).toOffsetDateTime());
        enqueue(after, change, event, action, "AUDIT", audit, now);
    }

    private void enqueue(Order order, String change, String event, String action, String target, Object payload, LocalDateTime now) {
        store.db().update("""
                INSERT INTO m3_event_outbox(event_id,business_change_id,order_id,event_type,target_service,
                    business_version,payload,trace_id,created_at,updated_at)
                VALUES (:event,:change,:order,:action,:target,:version,:payload,:change,:now,:now)
                """, Map.of("event", event, "change", change, "order", order.id(), "action", action, "target", target,
                "version", order.version(), "payload", encode(payload), "now", now));
    }

    String encode(Object payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Cannot serialize repair event", failure);
        }
    }

    <T> T decode(String payload, Class<T> type) {
        try {
            return json.readValue(payload, type);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Cannot read repair event", failure);
        }
    }
}
