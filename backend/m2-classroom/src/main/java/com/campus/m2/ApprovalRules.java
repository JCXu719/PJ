package com.campus.m2;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.DepartmentService;
import com.campus.d.space.service.RoomService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApprovalRules {
    public enum Role {
        DEPARTMENT_APPROVER(3, "院系"), CLASSROOM_ADMIN(4, "教室");

        final long id;
        final String scope;

        Role(long id, String scope) {
            this.id = id;
            this.scope = scope;
        }

        static Role resolve(long id) {
            for (Role role : values()) if (role.id == id) return role;
            throw ApiException.conflict("M2_UNKNOWN_ROLE", "规则包含不支持的审批角色");
        }
    }

    public record Step(String name, Role role) {}
    public record Input(String code, String name, String departmentId, String roomId,
                        Integer timeoutMinutes, List<Step> steps, Integer version) {}
    public record Toggle(Boolean enabled, Integer version) {}
    public record Rule(String id, String code, String name, String departmentId, String roomId,
                       int timeoutMinutes, List<Step> steps, boolean enabled, int version) {}
    record Change(long operatorId, String action, Rule before, Rule after) {}

    private final JdbcTemplate db;
    private final ApproverDirectory directory;
    private final DepartmentService departments;
    private final RoomService rooms;
    private final ObjectMapper json;

    public ApprovalRules(JdbcTemplate db, ApproverDirectory directory, DepartmentService departments,
                         RoomService rooms, ObjectMapper json) {
        this.db = db;
        this.directory = directory;
        this.departments = departments;
        this.rooms = rooms;
        this.json = json;
    }

    static void authorize(CurrentUser user) {
        if (user == null || user.roles() == null || user.roles().stream().noneMatch(g ->
                ("OPERATION_ADMIN".equals(g.getRoleCode()) || "SUPER_ADMIN".equals(g.getRoleCode()))
                        && "GLOBAL".equals(g.getScopeType()) && g.getScopeRefId() == null)) {
            throw ApiException.forbidden();
        }
    }

    static Long id(String value, String field) {
        if (value == null) return null;
        if (value.matches("[1-9][0-9]{0,18}")) {
            try { return Long.valueOf(value); }
            catch (NumberFormatException ignored) { /* exceeds signed BIGINT */ }
        }
        throw ApiException.validation(field, "须为有效正整数 ID");
    }

    private static void text(String value, String field, int limit) {
        if (value == null || value.isBlank() || value.codePointCount(0, value.length()) > limit) {
            throw ApiException.validation(field, "不能为空且最多 " + limit + " 个字符");
        }
    }

    static void validate(Input input) {
        text(input.code(), "code", 64);
        text(input.name(), "name", 100);
        if (input.timeoutMinutes() == null || input.timeoutMinutes() < 1) {
            throw ApiException.validation("timeoutMinutes", "审批时限须为正整数分钟");
        }
        if (input.steps() == null || input.steps().isEmpty()) {
            throw ApiException.validation("steps", "至少配置一个审批节点");
        }
        for (Step step : input.steps()) {
            if (step == null || step.role() == null) throw ApiException.validation("steps", "须指定审批角色");
            text(step.name(), "steps", 64);
        }
    }

    private void checkRange(Long department, Long room) {
        if (department != null && departments.list().stream().noneMatch(d -> department.equals(d.departmentId()))) {
            throw ApiException.validation("departmentId", "院系不存在");
        }
        if (room != null) rooms.getInternalRoomSnapshot(room);
    }

    private void checkApprovers(List<Step> steps, Long department, Long room) {
        if (steps.isEmpty()) throw ApiException.conflict("M2_EMPTY_CHAIN", "审批链为空");
        for (Step step : steps) {
            Long scope = step.role() == Role.DEPARTMENT_APPROVER ? department : room;
            if (directory.eligible(step.role().id, scope).isEmpty()) {
                throw ApiException.conflict("M2_NO_APPROVER", "没有覆盖该范围的审批人：" + step.name());
            }
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<Rule> list(CurrentUser user, int page, int size) {
        authorize(user);
        if (page < 1) throw ApiException.validation("page", "页码须为正整数");
        if (size < 1 || size > 100) throw ApiException.validation("size", "每页 1 至 100 条");
        long total = db.queryForObject("SELECT COUNT(*) FROM m2_approval_rule", Long.class);
        var ids = db.queryForList("SELECT id FROM m2_approval_rule ORDER BY id DESC LIMIT ? OFFSET ?",
                Long.class, size, (page - 1L) * size);
        return new PageResponse<>(ids.stream().map(this::read).toList(), page, size, total);
    }

    private Rule read(long id) {
        var steps = db.query("""
                SELECT step_no,step_name,approver_role_id,scope_type FROM m2_approval_rule_step
                WHERE rule_id=? ORDER BY step_no
                """, (r, i) -> {
            Role role = Role.resolve(r.getLong(3));
            if (r.getInt(1) != i + 1 || !role.scope.equals(r.getString(4))) {
                throw ApiException.conflict("M2_INVALID_CHAIN", "节点顺序或范围异常");
            }
            return new Step(r.getString(2), role);
        }, id);
        return db.queryForObject("""
                SELECT rule_code,rule_name,department_id,room_id,approval_timeout_minutes,status,version
                FROM m2_approval_rule WHERE id=?
                """, (r, i) -> new Rule(Long.toString(id), r.getString(1), r.getString(2), r.getString(3),
                r.getString(4), r.getInt(5), steps, "启用".equals(r.getString(6)), r.getInt(7)), id);
    }

    private Rule lock(long id, Integer version) {
        if (version == null || version < 0) throw ApiException.validation("version", "须提供当前版本");
        var versions = db.queryForList("SELECT version FROM m2_approval_rule WHERE id=? FOR UPDATE", Integer.class, id);
        if (versions.isEmpty()) throw ApiException.notFound("M2_RULE_NOT_FOUND", "规则不存在");
        if (!version.equals(versions.get(0))) throw ApiException.conflict("M2_RULE_CHANGED", "规则已修改，请刷新");
        return read(id);
    }

    @Transactional
    public Rule save(CurrentUser user, Long ruleId, Input input) {
        authorize(user);
        validate(input);
        Rule before = ruleId == null ? null : lock(ruleId, input.version());
        Long department = id(input.departmentId(), "departmentId");
        Long room = id(input.roomId(), "roomId");
        checkRange(department, room);
        String code = input.code().strip();
        if (before == null) {
            try {
                db.update("""
                        INSERT INTO m2_approval_rule(rule_code,rule_name,department_id,room_id,
                          approval_timeout_minutes,created_at,updated_at) VALUES(?,?,?,?,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                        """, code, input.name().strip(), department, room, input.timeoutMinutes());
            } catch (DuplicateKeyException duplicate) {
                throw ApiException.conflict("M2_RULE_CODE_EXISTS", "规则编码已存在");
            }
            ruleId = db.queryForObject("SELECT id FROM m2_approval_rule WHERE rule_code=?", Long.class, code);
        } else {
            if (!before.code().equals(code)) throw ApiException.validation("code", "规则编码不可变更");
            if (before.enabled()) checkApprovers(input.steps(), department, room);
            db.update("""
                    UPDATE m2_approval_rule SET rule_name=?,department_id=?,room_id=?,approval_timeout_minutes=?,
                      version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=?
                    """, input.name().strip(), department, room, input.timeoutMinutes(), ruleId);
            db.update("DELETE FROM m2_approval_rule_step WHERE rule_id=?", ruleId);
        }
        int number = 0;
        for (Step step : input.steps()) {
            db.update("""
                    INSERT INTO m2_approval_rule_step(rule_id,step_no,step_name,approver_role_id,
                      scope_type,created_at,updated_at) VALUES(?,?,?,?,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                    """, ruleId, ++number, step.name().strip(), step.role().id, step.role().scope);
        }
        return audit(user.id(), before == null ? "新建" : "编辑", before, read(ruleId));
    }

    @Transactional
    public Rule toggle(CurrentUser user, long ruleId, Toggle change) {
        authorize(user);
        if (change.enabled() == null) throw ApiException.validation("enabled", "须指定启停状态");
        Rule before = lock(ruleId, change.version());
        if (before.enabled() == change.enabled()) return before;
        if (change.enabled()) {
            Long department = id(before.departmentId(), "departmentId");
            Long room = id(before.roomId(), "roomId");
            checkRange(department, room);
            checkApprovers(before.steps(), department, room);
        }
        String status = change.enabled() ? "启用" : "停用";
        db.update("UPDATE m2_approval_rule SET status=?,version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=?", status, ruleId);
        return audit(user.id(), status, before, read(ruleId));
    }

    private Rule audit(long operator, String action, Rule before, Rule after) {
        // D does not yet accept rule events. No application or retry date until a compatible adapter exists.
        try {
            db.update("""
                    INSERT INTO m2_event_outbox(event_id,event_type,target_service,payload,status,next_retry_at,created_at,updated_at)
                    VALUES(?,'审批规则修改','审计服务',?,'待投递',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                    """, UUID.randomUUID().toString(), json.writeValueAsString(new Change(operator, action, before, after)));
            return after;
        } catch (JsonProcessingException invalid) {
            throw new IllegalStateException("无法记录规则审计", invalid);
        }
    }
}
