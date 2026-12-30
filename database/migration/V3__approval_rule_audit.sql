ALTER TABLE d_audit_log
    DROP CHECK chk_d_audit_log_business,
    ADD CONSTRAINT chk_d_audit_log_business_v3 CHECK (
        business_type IN ('RESERVATION', 'APPLICATION', 'REPAIR_ORDER', 'ROOM', 'SEAT', 'USER',
                          'NOTIFICATION', 'APPROVAL_RULE')
    );

UPDATE m2_event_outbox
SET status = '待投递', last_error = NULL, next_retry_at = TIMESTAMPADD(HOUR, 8, UTC_TIMESTAMP())
WHERE application_id IS NULL AND event_type = '审批规则修改' AND target_service = '审计服务'
  AND status = '投递失败' AND last_error = '待适配：D 尚无审批规则审计类型';
