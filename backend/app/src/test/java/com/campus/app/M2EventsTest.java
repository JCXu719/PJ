package com.campus.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import com.campus.m2.ApplicationEvents;
import com.campus.m2.EventDelivery;

@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "M2_TEST_DEMO_DB", matches = "true")
class M2EventsTest {
    @Autowired JdbcTemplate db;
    @Autowired ApplicationEvents events;
    @Autowired EventDelivery delivery;

    @Test
    void deliversOnlyToApproversAndReplaysWithSameKeys() {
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
        events.recordChange(901, "申请提交", 102L, null);
        delivery.deliver();
        assertEquals(2, count("m2_event_outbox WHERE application_id=901 AND status='已接收'"));
        db.update("UPDATE m2_event_outbox SET status='投递中',lease_until=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE application_id=901");
        delivery.deliver();
        assertEquals(1, count("d_notification WHERE source_module='M2' AND business_id='901' AND receiver_id=103"));
        assertEquals(1, count("d_audit_log WHERE source_module='M2' AND business_id='901'"));
        db.update("UPDATE m2_approval_task SET status='已关闭' WHERE application_id=901");
        db.update("UPDATE m2_event_outbox SET status='投递中',lease_until=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE application_id=901");
        delivery.deliver();
        assertEquals(1, count("m2_event_outbox WHERE application_id=901 AND status='投递失败' AND next_retry_at IS NULL"));
    }

    private int count(String source) {
        return db.queryForObject("SELECT COUNT(*) FROM " + source, Integer.class);
    }
}
