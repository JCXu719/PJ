package com.campus.m2;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
public class ClassroomSubmission {
    public record Input(String roomId, String organizationName, String purpose, Integer participantCount,
                        OffsetDateTime startAt, OffsetDateTime endAt, String requestId) {}
    private record Rule(long id, int version, int minutes, int priority) {}
    private record Step(int no, String name, long role, String scope) {}
    private record Existing(long id, String hash) {}

    private final JdbcTemplate db;
    private final AuthService auth;
    private final ClassroomAvailability availability;
    private final ApproverDirectory directory;
    private final ApplicationEvents events;
    private final ApplicationQueryService query;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    public ClassroomSubmission(JdbcTemplate db, AuthService auth, ClassroomAvailability availability,
            ApproverDirectory directory, ApplicationEvents events, ApplicationQueryService query,
            PlatformTransactionManager manager, ObjectMapper json) {
        this.db = db;
        this.auth = auth;
        this.availability = availability;
        this.directory = directory;
        this.events = events;
        this.query = query;
        this.tx = new TransactionTemplate(manager);
        this.json = json;
    }

    @PostMapping("/api/v1/classroom-applications")
    public ResponseEntity<Map<String,Object>> submit(@AuthenticationPrincipal CurrentUser user, @RequestBody Input input) {
        check(input.requestId(), "requestId", 64);
        check(input.organizationName(), "organizationName", 100);
        check(input.purpose(), "purpose", 500);
        if (input.roomId() == null) throw ApiException.validation("roomId", "请选择教室");
        long room = ApplicationQuery.positive(input.roomId(), "roomId");
        if (input.participantCount() == null || input.participantCount() <= 0) {
            throw ApiException.validation("participantCount", "人数须为正整数");
        }
        var slot = ClassroomAvailability.Slot.of(input.startAt(), input.endAt());
        var profile = auth.profile(user.id());
        if (profile.department() == null || profile.roles().stream().noneMatch(g ->
                ApplicationEligibility.allows(profile.department().departmentId(), g.roleCode(),
                        g.scopeType(), g.scopeRefId()))) throw ApiException.forbidden();
        String hash = digest(input, slot);
        long owner = user.id();
        Long existing = replay(owner, input.requestId(), hash);
        if (existing != null) return response(owner, existing, 200);
        try {
            Long id = tx.execute(ignored -> create(input, owner, profile.department().departmentId(), room, slot, hash));
            return response(owner, id, 201);
        } catch (DuplicateKeyException race) {
            Long winner = replay(owner, input.requestId(), hash);
            if (winner == null) throw race;
            return response(owner, winner, 200);
        }
    }

    private ResponseEntity<Map<String,Object>> response(long owner, long id, int status) {
        var scope = new ApplicationQuery(owner, false, Set.of(), Set.of(), null, null, null, null, 1, 1);
        var result = query.detail(scope, id);
        result.remove("approvalTasks");
        return ResponseEntity.status(status).body(result);
    }

    private static void check(String text, String field, int max) {
        if (text == null || text.isBlank() || text.codePointCount(0, text.length()) > max) {
            throw ApiException.validation(field, "不能为空，最多 " + max + " 字");
        }
    }

    private String digest(Input input, ClassroomAvailability.Slot slot) {
        try {
            byte[] bytes = json.writeValueAsBytes(List.of(input.roomId(), input.organizationName(), input.purpose(),
                    input.participantCount(), slot.start(), slot.end()));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("请求摘要生成失败", ex);
        }
    }

    private Long replay(long owner, String key, String hash) {
        var rows = db.query("SELECT id,request_hash FROM m2_classroom_application WHERE applicant_id=? AND request_id=?",
                (r, i) -> new Existing(r.getLong(1), r.getString(2)), owner, key);
        if (rows.isEmpty()) return null;
        if (!hash.equals(rows.get(0).hash())) throw ApiException.conflict("M2_REQUEST_CONFLICT", "请求标识已用于不同内容");
        return rows.get(0).id();
    }

    private static ApiException noRule() {
        return ApiException.conflict("M2_RULE_UNAVAILABLE", "审批规则缺失、重复或没有可用审批人，请联系管理员");
    }

    private long create(Input input, long owner, long department, long room, ClassroomAvailability.Slot slot, String hash) {
        slot.requireFuture();
        try {
            availability.requireAvailable(room, department, slot, input.participantCount());
        } catch (ApiException ex) {
            if ("ROOM_NOT_FOUND".equals(ex.getCode())) throw ApiException.notFound("M2_ROOM_NOT_FOUND", "教室不存在");
            throw ex;
        }
        var rules = db.query("""
                SELECT id,version,approval_timeout_minutes,
                       (room_id IS NOT NULL)*2+(department_id IS NOT NULL) AS priority
                FROM m2_approval_rule WHERE status='启用' AND (department_id IS NULL OR department_id=?)
                  AND (room_id IS NULL OR room_id=?) ORDER BY priority DESC,id LIMIT 2 FOR SHARE
                """, (r,i) -> new Rule(r.getLong(1), r.getInt(2), r.getInt(3), r.getInt(4)), department, room);
        if (rules.isEmpty() || rules.size()>1 && rules.get(0).priority()==rules.get(1).priority()) throw noRule();
        Rule rule = rules.get(0);
        var steps = db.query("""
                SELECT step_no,step_name,approver_role_id,scope_type FROM m2_approval_rule_step
                WHERE rule_id=? ORDER BY step_no FOR SHARE
                """, (r,i) -> new Step(r.getInt(1),r.getString(2),r.getLong(3),r.getString(4)), rule.id());
        if (steps.isEmpty()) throw noRule();
        for (int i=0; i<steps.size(); i++) {
            Step step = steps.get(i);
            if (step.no()!=i+1 || !(step.role()==3 && "院系".equals(step.scope())
                    || step.role()==4 && "教室".equals(step.scope()))) throw noRule();
            if (directory.eligible(step.role(), step.role()==3 ? department : room).stream()
                    .noneMatch(id -> id != owner)) throw noRule();
        }
        String number = UUID.randomUUID().toString().replace("-", "");
        if (db.update("""
                INSERT INTO m2_classroom_application(application_no,applicant_id,department_id,room_id,organization_name,
                  purpose,participant_count,start_at,end_at,current_step_no,rule_id,rule_version,deadline_at,
                  request_id,request_hash,created_at,updated_at)
                SELECT ?,?,?,?,?,?,?,?,?,1,?,?,LEAST(TIMESTAMPADD(MINUTE,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())),?),?,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE ?>TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                """, number,owner,department,room,input.organizationName(),input.purpose(),input.participantCount(),
                slot.start(),slot.end(),rule.id(),rule.version(),rule.minutes(),slot.start(),input.requestId(),
                hash,slot.start()) != 1) throw ApiException.validation("startAt","开始时间已过");
        long id = db.queryForObject("SELECT id FROM m2_classroom_application WHERE application_no=?", Long.class, number);
        for (Step step : steps) {
            db.update("""
                    INSERT INTO m2_approval_task(application_id,step_no,step_name,approver_role_id,scope_type,
                      scope_ref_id,status,activated_at,created_at,updated_at)
                    VALUES(?,?,?,?,?,?,?,IF(?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),NULL),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                    """, id,step.no(),step.name(),step.role(),step.scope(),step.role()==3 ? department : room,
                    step.no()==1 ? "待处理" : "未开始",step.no()==1);
        }
        db.update("""
                INSERT INTO m2_application_log(application_id,operator_id,operator_type,action,to_status,request_id,created_at)
                VALUES(?,?,'用户','提交申请','待审批',?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """,id,owner,input.requestId());
        events.recordChange(id,"申请提交",owner,null);
        return id;
    }
}
