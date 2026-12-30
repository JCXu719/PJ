package com.campus.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import com.campus.m2.ApplicationExpiry;
import com.campus.m2.EventDelivery;

@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "M2_TEST_DEMO_DB", matches = "true")
class M2ExpiryTest {
    @Autowired JdbcTemplate db;
    @Autowired ApplicationExpiry expiry;
    @Autowired EventDelivery delivery;

    @org.junit.jupiter.api.BeforeEach
    void setup() {
        db.update("""
                INSERT INTO m2_approval_rule(id,rule_code,rule_name,approval_timeout_minutes,created_at,updated_at)
                VALUES(901,'event-test','测试',60,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
        db.update("""
                INSERT INTO m2_classroom_application(id,application_no,applicant_id,department_id,room_id,
                  organization_name,purpose,participant_count,start_at,end_at,current_step_no,rule_id,rule_version,
                  deadline_at,request_id,request_hash,created_at,updated_at)
                VALUES(901,'A901',102,7,9,'测试','会议',5,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 2 DAY,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 3 DAY,1,901,1,
                  TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 1 DAY,'req901','test',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
        db.update("""
                INSERT INTO m2_approval_task(application_id,step_no,step_name,approver_role_id,scope_type,
                  scope_ref_id,status,activated_at,created_at,updated_at)
                VALUES(901,1,'院系',3,'院系',7,'待处理',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
    }

    @Test
    void expiresOnceAtBoundaryAndClosesTasks() {
        expiry.scan();
        assertEquals("待审批", state());
        db.update("UPDATE m2_classroom_application SET deadline_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=901");
        expiry.scan();
        expiry.scan();
        assertEquals("超时撤销", state());
        assertEquals("已关闭", db.queryForObject("SELECT status FROM m2_approval_task WHERE application_id=901", String.class));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM m2_application_log WHERE application_id=901", Integer.class));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM m2_resource_sync WHERE application_id=901", Integer.class));
        delivery.deliver();
        assertEquals(1, db.queryForObject("""
                SELECT COUNT(*) FROM d_notification WHERE source_module='M2' AND business_id='901' AND receiver_id=102
                """, Integer.class));
    }

    @Test
    void queuesReleaseOnlyOnceWhenConfirmationMayHaveSucceeded() {
        db.update("""
                UPDATE m2_classroom_application SET status='资源确认中',current_step_no=NULL,
                  resource_revision=1,resource_status='占用处理中',deadline_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=901
                """);
        expiry.scan();
        expiry.scan();
        assertEquals("超时撤销", state());
        assertEquals("释放处理中", db.queryForObject(
                "SELECT resource_status FROM m2_classroom_application WHERE id=901", String.class));
        assertEquals(2L, db.queryForObject("""
                SELECT resource_revision FROM m2_resource_sync WHERE application_id=901 AND desired_state='释放'
                """, Long.class));
    }

    private String state() {
        return db.queryForObject("SELECT status FROM m2_classroom_application WHERE id=901", String.class);
    }
}
