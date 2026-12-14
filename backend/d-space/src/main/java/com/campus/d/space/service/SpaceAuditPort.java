package com.campus.d.space.service;

import com.campus.common.exception.ApiException;
import java.time.OffsetDateTime;
import org.springframework.http.HttpStatus;

/** D-A-001。尚无生产适配器，跨模块事务策略确认前不在此处发起 HTTP 调用。 */
public interface SpaceAuditPort {

    record Event(
            String requestKey, String sourceModule, String businessType, String businessId,
            long roomId, Long departmentId, long operatorId, String action,
            String beforeStatus, String afterStatus, String detail, String result, OffsetDateTime occurredAt) {
    }

    /** 仅在可靠保存后返回正数 receiptId，失败抛出异常。 */
    long append(Event event);

    static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AUDIT_UNAVAILABLE", "操作审计不可用，变更未提交");
    }

    static void requireReceipt(SpaceAuditPort port, Event event) {
        long receipt;
        try {
            receipt = port.append(event);
        } catch (RuntimeException ex) {
            throw unavailable();
        }
        if (receipt <= 0) {
            throw unavailable();
        }
    }
}
