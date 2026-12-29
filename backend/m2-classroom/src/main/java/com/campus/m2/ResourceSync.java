package com.campus.m2;

import com.campus.common.exception.ApiException;
import java.time.LocalDateTime;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ResourceSync {
    private static final Logger LOG = LoggerFactory.getLogger(ResourceSync.class);
    private static final Set<String> CONFLICTS = Set.of("M2_ROOM_UNAVAILABLE","ROOM_UNDER_MAINTENANCE",
            "ROOM_ALREADY_OCCUPIED","ROOM_HAS_CHECKED_IN_RESERVATIONS","RESOURCE_UNAVAILABLE","ROOM_NOT_FOUND");
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final M1ClassroomBridge bridge;
    private final ClassroomAvailability availability;
    private final ApplicationEvents events;

    public ResourceSync(JdbcTemplate db, PlatformTransactionManager manager, M1ClassroomBridge bridge,
                        ClassroomAvailability availability, ApplicationEvents events) {
        this.db = db;
        this.bridge = bridge;
        this.availability = availability;
        this.events = events;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setTimeout(15);
    }

    @org.springframework.beans.factory.annotation.Value("${m2.sync.alert-after:3}")
    private int alertAfter;

    private record Job(long id, long app, long revision, String target, int version, int retries) {}
    private record Snapshot(long room, long department, int count, LocalDateTime start, LocalDateTime end,
                            String state, long revision, boolean inTime) {}

    private static final String DUE = """
            ((status IN ('待执行','执行失败') AND next_retry_at<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
              OR (status='执行中' AND lease_until<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())))
            """;

    @Scheduled(fixedDelayString = "${m2.sync.delay:10000}")
    public void scan() {
        endReservations();
        if (!bridge.installed()) return;
        var jobs = db.query("""
                SELECT id,application_id,resource_revision,desired_state,version,retry_count
                FROM m2_resource_sync WHERE
                """ + DUE + " ORDER BY next_retry_at,id LIMIT 50", (r,i) -> new Job(r.getLong(1),r.getLong(2),
                r.getLong(3),r.getString(4),r.getInt(5),r.getInt(6)));
        for (var job : jobs) {
            try {
                tx.executeWithoutResult(ignored -> execute(job, null));
            } catch (RuntimeException failure) {
                // M1 and M2 share a transaction. Record a failure only after that transaction rolled back.
                try {
                    tx.executeWithoutResult(ignored -> execute(job, failure));
                } catch (RuntimeException storageFailure) {
                    LOG.warn("M2 资源任务未能记录结果，等待重试，任务 ID {}", job.id());
                }
            }
        }
    }

    private void execute(Job job, RuntimeException failure) {
        var row = db.queryForObject("""
                SELECT room_id,department_id,participant_count,start_at,end_at,status,resource_revision,
                       deadline_at>TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) AND start_at>TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                FROM m2_classroom_application WHERE id=? FOR UPDATE
                """, (r,i) -> new Snapshot(r.getLong(1),r.getLong(2),r.getInt(3),
                r.getObject(4,LocalDateTime.class),r.getObject(5,LocalDateTime.class),
                r.getString(6),r.getLong(7),r.getBoolean(8)), job.app());
        if (db.update("""
                UPDATE m2_resource_sync SET status='执行中',lease_until=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 1 MINUTE,
                  version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=? AND version=? AND
                """ + DUE, job.id(),job.version()) != 1) return;
        boolean release = "释放".equals(job.target());
        boolean valid = release ? Set.of("已撤销","超时撤销","已驳回","已结束").contains(row.state())
                : "资源确认中".equals(row.state()) && row.inTime();
        if (row.revision() != job.revision() || !valid) {
            finish(job,"已过时",null);
            return;
        }
        if (failure != null) {
            if (!release && failure instanceof ApiException api && CONFLICTS.contains(api.getCode())) {
                complete(job,false);
            } else {
                retry(job);
            }
            return;
        }
        if (release) {
            release(job, row);
            return;
        }
        bridge.lock(row.room());
        try {
            availability.requireAvailable(row.room(),row.department(),
                    new ClassroomAvailability.Slot(row.start(),row.end()),row.count());
        } catch (ApiException unavailable) {
            // No M1 write has happened yet. Keep the room lock until the conflict is recorded.
            if (!"M2_ROOM_UNAVAILABLE".equals(unavailable.getCode())) throw unavailable;
            complete(job,false);
            return;
        }
        long operator = db.queryForObject("""
                SELECT operator_id FROM m2_approval_task WHERE application_id=? AND status='已通过'
                ORDER BY step_no DESC LIMIT 1
                """,Long.class,job.app());
        bridge.occupy(Long.toString(job.app()),row.room(),row.start(),row.end(),operator);
        complete(job,true);
    }

    private void complete(Job job, boolean success) {
        String state = success ? "已批准" : "资源冲突";
        if (db.update("""
                UPDATE m2_classroom_application SET status=?,resource_status=?,approved_at=IF(?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),NULL),
                  closed_at=IF(?,NULL,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())),close_reason=IF(?,NULL,'教室时段不可用'),updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),version=version+1
                WHERE id=? AND status='资源确认中' AND resource_revision=? AND deadline_at>TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) AND start_at>TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                """,state,success ? "已占用" : "未占用",success,success,success,job.app(),job.revision()) != 1) {
            throw new IllegalStateException("确认时已超时");
        }
        finish(job,success ? "已成功" : "执行失败",success ? null : "教室时段不可用");
        log(job.app(),success ? "占用确认" : "资源冲突","资源确认中",state);
        events.recordChange(job.app(),success ? "申请批准" : "资源冲突",null,"资源确认中");
    }

    private void log(long id, String action, String before, String after) {
        db.update("""
                INSERT INTO m2_application_log(application_id,operator_type,action,from_status,to_status,created_at)
                VALUES(?,'系统',?,?,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """,id,action,before,after);
    }

    private void finish(Job job, String status, String error) {
        db.update("""
                UPDATE m2_resource_sync SET status=?,lease_until=NULL,next_retry_at=NULL,last_error=?,
                  remote_reference=?,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=?
                """,status,error,"已成功".equals(status) ? Long.toString(job.app()) : null,job.id());
    }

    private void retry(Job job) {
        int seconds = Math.min(3600, 30 << Math.min(7,job.retries()));
        db.update("""
                UPDATE m2_resource_sync SET status='执行失败',lease_until=NULL,retry_count=retry_count+1,
                  last_error='未取得资源确认',next_retry_at=TIMESTAMPADD(SECOND,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())),updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=?
                """,seconds,job.id());
        db.update("""
                UPDATE m2_classroom_application SET resource_status='同步失败',updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),version=version+1
                WHERE id=? AND resource_status<>'同步失败'
                """,job.app());
        if (job.retries() + 1 == Math.max(1, alertAfter)) events.alertOperators(job.app(),job.revision());
    }

    private void release(Job job, Snapshot row) {
        // Preserve the initiating user where available. Timeout cleanup has no human operator.
        Long user = db.queryForObject("""
                SELECT MAX(operator_id) FROM m2_application_log WHERE application_id=?
                AND action IN ('主动撤销','审批驳回')
                """, Long.class, job.app());
        bridge.release(Long.toString(job.app()), row.room(), user == null ? 0L : user, row.state());
        db.update("""
                UPDATE m2_classroom_application SET resource_status='已释放',version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                WHERE id=? AND resource_revision=?
                """, job.app(),job.revision());
        finish(job,"已成功",null);
        events.releaseConfirmed(job.app());
    }

    private void endReservations() {
        for (long id : db.queryForList("""
                SELECT id FROM m2_classroom_application WHERE status='已批准' AND end_at<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                ORDER BY end_at LIMIT 100
                """, Long.class)) {
            tx.executeWithoutResult(ignored -> {
                // M1 constraints use [start,end), so no restriction survives the end time.
                if (db.update("""
                        UPDATE m2_classroom_application SET status='已结束',closed_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),resource_status='已释放',
                          version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=? AND status='已批准' AND end_at<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                        """, id) == 1) {
                    log(id,"预约结束","已批准","已结束");
                    events.recordChange(id,"预约结束",null,"已批准");
                }
            });
        }
    }
}
