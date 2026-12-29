package com.campus.m2;

import com.campus.d.notifyaudit.NotificationRelevance;
import com.campus.d.notifyaudit.NotifyContracts.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApplicationEvents implements NotificationRelevance {
    private final JdbcTemplate db;
    private final ApproverDirectory directory;
    private final ObjectMapper json;

    public ApplicationEvents(JdbcTemplate db, ApproverDirectory directory, ObjectMapper json) {
        this.db = db;
        this.directory = directory;
        this.json = json;
    }

    private record Snapshot(long applicant, long room, long department, String status, Long task,
                            Long role, Long scope, boolean active) {}

    private List<Snapshot> snapshot(long id) {
        return db.query("""
                SELECT a.applicant_id,a.room_id,a.department_id,a.status,t.id,t.approver_role_id,
                       t.scope_ref_id,a.deadline_at > TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                FROM m2_classroom_application a LEFT JOIN m2_approval_task t
                  ON t.application_id=a.id AND t.step_no=a.current_step_no AND t.status='待处理'
                WHERE a.id=?
                """, (r, i) -> new Snapshot(r.getLong(1), r.getLong(2), r.getLong(3), r.getString(4),
                r.getObject(5, Long.class), r.getObject(6, Long.class), r.getObject(7, Long.class), r.getBoolean(8)), id);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordChange(long id, String event, Long operator, String before) {
        var row = snapshot(id).get(0);
        String business = Long.toString(id);
        String auditId = UUID.randomUUID().toString();
        save(auditId, id, event, "审计服务", new Audit(auditId, Source.M2, Business.APPLICATION, business,
                row.room(), row.department(), operator, event, before, row.status(), null, Result.SUCCESS,
                OffsetDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0)));

        boolean pending = "待审批".equals(row.status());
        if (pending && (row.task() == null || !row.active())) return;
        List<Long> recipients = pending ? directory.eligible(row.role(), row.scope()).stream()
                .filter(user -> user != row.applicant()).toList() : List.of(row.applicant());
        for (long recipient : recipients) {
            String key = UUID.randomUUID().toString();
            String type = pending ? "TODO-" + row.task() : row.status();
            save(key, id, event, "通知服务", new Notification(key, Source.M2, Business.APPLICATION, business,
                    row.room(), row.department(), List.of(recipient), type,
                    pending ? "有新的教室申请待审批，请登录审批中心查看。" : "教室申请状态已更新为" + row.status() + "，请登录查看。"));
        }
    }

    private void save(String key, long id, String event, String target, Object payload) {
        try {
            db.update("""
                    INSERT INTO m2_event_outbox(event_id,application_id,event_type,target_service,payload,
                      next_retry_at,created_at,updated_at) VALUES(?,?,?,?,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                    """, key, id, event, target, json.writeValueAsString(payload));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("无法保存申请事件", ex);
        }
    }

    @Override
    public Source source() { return Source.M2; }

    @Override
    public boolean stillNeeded(String businessId, String type, long receiver) {
        if (businessId == null || !businessId.matches("[1-9][0-9]{0,18}")) return false;
        long id;
        try { id = Long.parseLong(businessId); }
        catch (NumberFormatException invalid) { return false; }
        if (type != null && type.startsWith("SYNC-")) {
            return directory.operationsAdmins().contains(receiver) && Boolean.TRUE.equals(db.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM m2_classroom_application WHERE id=? AND resource_status='同步失败'
                      AND CONCAT('SYNC-',resource_revision)=?)
                    """, Boolean.class,id,type));
        }
        return snapshot(id).stream().anyMatch(row -> {
            if (!"待审批".equals(row.status())) return receiver == row.applicant() && row.status().equals(type);
            return row.active() && row.task() != null && ("TODO-" + row.task()).equals(type)
                    && receiver != row.applicant() && directory.eligible(row.role(), row.scope()).contains(receiver);
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseConfirmed(long id) {
        var row = snapshot(id).get(0);
        String key = UUID.randomUUID().toString();
        save(key, id, row.status().equals("已撤销") ? "主动撤销" :
                row.status().equals("已驳回") ? "审批驳回" : "超时撤销", "审计服务",
                new Audit(key, Source.M2, Business.APPLICATION, Long.toString(id), row.room(), row.department(),
                        null, "释放确认", row.status(), row.status(), "已收到 M1 释放确认", Result.SUCCESS,
                        OffsetDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void alertOperators(long id, long revision) {
        var row = snapshot(id).get(0);
        for (long admin : directory.operationsAdmins()) {
            String key = UUID.randomUUID().toString();
            save(key, id, "资源同步异常", "通知服务", new Notification(key, Source.M2, Business.APPLICATION,
                    Long.toString(id), row.room(), row.department(), List.of(admin), "SYNC-" + revision,
                    "教室资源同步多次失败，请检查 M1 服务和资源同步记录。"));
        }
    }
}
