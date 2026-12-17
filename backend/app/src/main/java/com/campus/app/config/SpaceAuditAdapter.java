package com.campus.app.config;

import com.campus.d.notifyaudit.NotifyContracts;
import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.space.service.SpaceAuditPort;
import org.springframework.stereotype.Component;

/**
 * 将 D-Space 的 SpaceAuditPort 装配到公共通知与审计模块（d-notify-audit）的进程内 Java Service，
 * 在模块化单体内共享同一数据库事务，确保主数据变更与审计日志原子提交或回滚。
 */
@Component
public class SpaceAuditAdapter implements SpaceAuditPort {

    private final NotifyService notifyService;

    public SpaceAuditAdapter(NotifyService notifyService) {
        this.notifyService = notifyService;
    }

    @Override
    public long append(Event event) {
        var audit = new NotifyContracts.Audit(
                event.requestKey(),
                NotifyContracts.Source.valueOf(event.sourceModule()),
                NotifyContracts.Business.valueOf(event.businessType()),
                event.businessId(),
                event.roomId(),
                event.departmentId(),
                event.operatorId(),
                event.action(),
                event.beforeStatus(),
                event.afterStatus(),
                event.detail(),
                NotifyContracts.Result.valueOf(event.result()),
                event.occurredAt());
        return notifyService.append(audit).receipt().receiptId();
    }
}
