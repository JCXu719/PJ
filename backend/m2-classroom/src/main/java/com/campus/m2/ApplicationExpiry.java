package com.campus.m2;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ApplicationExpiry {
    private static final Logger LOG = LoggerFactory.getLogger(ApplicationExpiry.class);
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ApplicationEvents events;

    public ApplicationExpiry(JdbcTemplate db, PlatformTransactionManager manager, ApplicationEvents events) {
        this.db = db;
        this.tx = new TransactionTemplate(manager);
        this.events = events;
    }

    record Candidate(long id, int version, String status, boolean release) {}

    @Scheduled(fixedDelayString = "${m2.expiry.delay:30000}")
    public void scan() {
        long cursor = 0;
        while (true) {
            List<Candidate> batch = db.query("""
                    SELECT id,version,status,resource_status FROM m2_classroom_application
                    WHERE id>? AND status IN ('待审批','资源确认中') AND deadline_at<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                    ORDER BY id LIMIT 100
                    """, (r, i) -> new Candidate(r.getLong(1), r.getInt(2), r.getString(3),
                    "资源确认中".equals(r.getString(3)) || !"未占用".equals(r.getString(4))), cursor);
            if (batch.isEmpty()) return;
            for (Candidate candidate : batch) {
                cursor = candidate.id();
                try {
                    tx.executeWithoutResult(ignored -> expire(candidate));
                } catch (RuntimeException failed) {
                    LOG.warn("M2 超时事务失败，下一轮重试，申请 ID {}", cursor);
                }
            }
        }
    }

    void expire(Candidate row) {
        // Recheck version, deadline and status atomically after the scan.
        int claimed = db.update("""
                UPDATE m2_classroom_application SET status='超时撤销', current_step_no=NULL,
                  closed_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),close_reason='审批超时',version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),
                  resource_revision=resource_revision+?,resource_status=IF(?,'释放处理中',resource_status)
                WHERE id=? AND version=? AND status=? AND deadline_at<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                """, row.release() ? 1 : 0, row.release(), row.id(), row.version(), row.status());
        if (claimed == 0) return;

        db.update("""
                UPDATE m2_approval_task SET status='已关闭',version=version+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                WHERE application_id=? AND status IN ('待处理','未开始')
                """, row.id());
        db.update("""
                INSERT INTO m2_application_log(application_id,operator_type,action,from_status,to_status,detail,created_at)
                VALUES(?,'系统','超时撤销',?,'超时撤销','审批截止时间已到',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """, row.id(), row.status());
        if (row.release()) {
            db.update("""
                    UPDATE m2_resource_sync SET status='已过时',updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                    WHERE application_id=? AND desired_state='占用' AND status IN ('待执行','执行失败')
                    """, row.id());
            db.update("""
                    INSERT INTO m2_resource_sync(application_id,resource_revision,desired_state,idempotency_key,
                      payload,next_retry_at,created_at,updated_at)
                    SELECT id,resource_revision,'释放',CONCAT('M2-release-',id,'-',resource_revision),
                      JSON_OBJECT('applicationId',CAST(id AS CHAR),'roomId',CAST(room_id AS CHAR),
                        'resourceRevision',resource_revision),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                    FROM m2_classroom_application WHERE id=?
                    """, row.id());
        }
        events.recordChange(row.id(), "超时撤销", null, row.status());
    }
}
