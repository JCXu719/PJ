package com.campus.m2;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApplicationActions {
    private final JdbcTemplate db;
    private final ApplicationEvents events;

    public ApplicationActions(JdbcTemplate db, ApplicationEvents events) {
        this.db = db;
        this.events = events;
    }

    public record Decision(String taskId, Integer version, String opinion) {}
    record Application(long id, long owner, long department, long room, String status,
                       int version, int step, String resource) {}
    record Task(long id, int step, long role, String scope, long ref, String status) {}

    private Application lock(long id) {
        return db.query("""
                SELECT applicant_id,department_id,room_id,status,version,current_step_no,resource_status
                FROM m2_classroom_application WHERE id=? FOR UPDATE
                """, (r, i) -> new Application(id, r.getLong(1), r.getLong(2), r.getLong(3),
                r.getString(4), r.getInt(5), r.getInt(6), r.getString(7)), id)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("M2_APPLICATION_NOT_FOUND", "申请不存在"));
    }

    static void checkAccess(CurrentUser user, Application app, Task task) {
        boolean department = task.role() == 3 && "院系".equals(task.scope()) && task.ref() == app.department();
        boolean room = task.role() == 4 && "教室".equals(task.scope()) && task.ref() == app.room();
        if ((!department && !room) || user.id() == app.owner()) throw ApiException.forbidden();
        String role = department ? "DEPARTMENT_APPROVER" : "CLASSROOM_ADMIN";
        String scope = department ? "DEPARTMENT" : "ROOM";
        if (user.roles().stream().noneMatch(g -> role.equals(g.getRoleCode())
                && (("GLOBAL".equals(g.getScopeType()) && g.getScopeRefId() == null)
                || (scope.equals(g.getScopeType()) && Long.valueOf(task.ref()).equals(g.getScopeRefId()))))) {
            throw ApiException.forbidden();
        }
    }

    private static ApiException changed() {
        return ApiException.conflict("M2_STATE_CHANGED", "申请状态已变化或已到截止时间，请刷新");
    }

    static void validate(Integer version, String text, String field, boolean required) {
        if (version == null || version < 0) throw ApiException.validation("version", "请提供当前版本");
        if ((required && (text == null || text.isBlank())) ||
                (text != null && text.codePointCount(0, text.length()) > 500)) {
            throw ApiException.validation(field, "请填写有效内容，最多 500 字");
        }
    }

    private List<Task> tasks(long id) {
        return db.query("""
                SELECT id,step_no,approver_role_id,scope_type,scope_ref_id,status
                FROM m2_approval_task WHERE application_id=? ORDER BY step_no FOR UPDATE
                """, (r, i) -> new Task(r.getLong(1), r.getInt(2), r.getLong(3),
                r.getString(4), r.getLong(5), r.getString(6)), id);
    }

    private Task current(CurrentUser user, Application app, List<Task> chain, Decision input) {
        if (input.taskId() == null) throw ApiException.validation("taskId", "请提供当前任务");
        long taskId = ApplicationQuery.positive(input.taskId(), "taskId");
        if (app.version() != input.version() || !"待审批".equals(app.status())
                || app.step() < 1 || app.step() > chain.size()) throw changed();
        for (int i = 0; i < chain.size(); i++) {
            String expected = i + 1 < app.step() ? "已通过" : i + 1 == app.step() ? "待处理" : "未开始";
            if (chain.get(i).step() != i + 1 || !expected.equals(chain.get(i).status())) throw changed();
        }
        Task task = chain.get(app.step() - 1);
        checkAccess(user, app, task);
        if (task.id() != taskId) throw changed();
        return task;
    }

    @Transactional
    public void approve(CurrentUser user, long id, Decision input) {
        validate(input.version(), input.opinion(), "opinion", false);
        Application app = lock(id);
        List<Task> chain = tasks(id);
        Task task = current(user, app, chain, input);
        boolean last = app.step() == chain.size();
        String after = last ? "资源确认中" : "待审批";
        if (db.update("""
                UPDATE m2_classroom_application SET status=?, current_step_no=?,version=version+1,
                  resource_status=IF(?,'占用处理中',resource_status),resource_revision=resource_revision+?,
                  updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                WHERE id=? AND version=? AND status='待审批' AND deadline_at>TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) AND resource_status='未占用'
                """, after, last ? null : app.step()+1, last, last ? 1 : 0, id, app.version()) != 1) throw changed();
        finishTask(task, user, "已通过", input.opinion());
        if (last) {
            db.update("""
                    INSERT INTO m2_resource_sync(application_id,resource_revision,desired_state,idempotency_key,
                        payload,next_retry_at,created_at,updated_at)
                    SELECT id,resource_revision,'占用',CONCAT('M2-occupy-',id,'-',resource_revision),
                        JSON_OBJECT('applicationId',CAST(id AS CHAR),'roomId',CAST(room_id AS CHAR),
                          'startAt',start_at,'endAt',end_at,'resourceRevision',resource_revision),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                    FROM m2_classroom_application WHERE id=?
                    """, id);
        } else if (db.update("""
                UPDATE m2_approval_task SET status='待处理',activated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                WHERE application_id=? AND step_no=? AND status='未开始'
                """, id, app.step()+1) != 1) throw changed();
        record(app, task.id(), user.id(), "审批通过", after, input.opinion());
    }

    private void finishTask(Task task, CurrentUser user, String status, String opinion) {
        if (db.update("""
                UPDATE m2_approval_task SET status=?,operator_id=?,opinion=?,acted_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),
                  version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=? AND status='待处理'
                """, status, user.id(), opinion, task.id()) != 1) throw changed();
    }

    private void record(Application app, Long task, long operator, String action, String after, String detail) {
        db.update("""
                INSERT INTO m2_application_log(application_id,task_id,operator_id,operator_type,action,
                  from_status,to_status,detail,created_at) VALUES(?,?,?,'用户',?,?,?,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """, app.id(), task, operator, action, app.status(), after, detail);
        events.recordChange(app.id(), action, operator, app.status());
    }

    @Transactional
    public void reject(CurrentUser user, long id, Decision input) {
        validate(input.version(), input.opinion(), "opinion", true);
        Application app = lock(id);
        Task task = current(user, app, tasks(id), input);
        String reason = input.opinion().strip();
        boolean release = needsRelease(app);
        if (db.update("""
                UPDATE m2_classroom_application SET status='已驳回',current_step_no=NULL,closed_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),
                  close_reason=?,version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),resource_revision=resource_revision+?,
                  resource_status=IF(?,'释放处理中',resource_status)
                WHERE id=? AND status='待审批' AND version=? AND deadline_at>TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                """, reason, release ? 1 : 0, release, id, app.version()) != 1) throw changed();
        finishTask(task, user, "已驳回", reason);
        closeOutstanding(id, release);
        record(app, task.id(), user.id(), "审批驳回", "已驳回", reason);
    }

    static boolean needsRelease(Application app) {
        return "资源确认中".equals(app.status()) || "已批准".equals(app.status())
                || !List.of("未占用", "已释放").contains(app.resource());
    }

    private void closeOutstanding(long id, boolean release) {
        db.update("""
                UPDATE m2_approval_task SET status='已关闭',version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                WHERE application_id=? AND status IN ('待处理','未开始')
                """, id);
        if (!release) return;
        db.update("""
                UPDATE m2_resource_sync SET status='已过时',updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                WHERE application_id=? AND desired_state='占用' AND status IN ('待执行','执行失败')
                """, id);
        db.update("""
                INSERT INTO m2_resource_sync(application_id,resource_revision,desired_state,idempotency_key,
                  payload,next_retry_at,created_at,updated_at)
                SELECT id,resource_revision,'释放',CONCAT('M2-release-',id,'-',resource_revision),
                  JSON_OBJECT('applicationId',CAST(id AS CHAR),'roomId',CAST(room_id AS CHAR),
                    'resourceRevision',resource_revision),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                FROM m2_classroom_application WHERE id=?
                """, id);
    }

    public record Cancellation(Integer version, String reason) {}

    static void checkOwner(CurrentUser user, Application app) {
        if (!user.hasRole("TEACHER") || user.id() != app.owner()) throw ApiException.forbidden();
    }

    @Transactional
    public void cancel(CurrentUser user, long id, Cancellation input) {
        validate(input.version(), input.reason(), "reason", true);
        Application app = lock(id);
        checkOwner(user, app);
        String reason = input.reason().strip();
        boolean release = needsRelease(app);
        if (db.update("""
                UPDATE m2_classroom_application SET status='已撤销',current_step_no=NULL,closed_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),
                  close_reason=?,version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),resource_revision=resource_revision+?,
                  resource_status=IF(?,'释放处理中',resource_status)
                WHERE id=? AND applicant_id=? AND version=? AND start_at>TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                  AND status IN ('待审批','资源确认中','已批准')
                """, reason, release ? 1 : 0, release, id, user.id(), input.version()) != 1) throw changed();
        closeOutstanding(id, release);
        record(app, null, user.id(), "主动撤销", "已撤销", reason);
    }
}
