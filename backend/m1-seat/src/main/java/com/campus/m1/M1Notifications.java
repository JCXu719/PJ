package com.campus.m1;

import com.campus.d.notifyaudit.NotifyContracts;
import com.campus.d.notifyaudit.NotifyService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class M1Notifications {
    private final M1Store store;
    private final Optional<NotifyService> notifications;

    M1Notifications(M1Store store, Optional<NotifyService> notifications) {
        this.store = store;
        this.notifications = notifications;
    }

    static String key(long id, String type) {
        return "m1-remind:" + type + ":" + id;
    }

    // M1-008: 先用预约和类型的唯一键占位。入队和占位在同一业务事务内提交。
    static void enqueue(M1Store store, Optional<NotifyService> notifications,
            long id, long student, long room, Long department, String type, String content, LocalDateTime now) {
        if (!store.claimNotification(id, student, type, content, now)) {
            return;
        }
        try {
            notifications.orElseThrow().submitInSavepoint(new NotifyContracts.Notification(
                    key(id, type), NotifyContracts.Source.M1, NotifyContracts.Business.RESERVATION,
                    Long.toString(id), room, department, List.of(student), type, content));
        } catch (RuntimeException error) {
            store.finishNotification(id, type, null, "通知提交失败");
        }
    }

    // 只读取 D 的投递结果，不重新提交。即使进程重启，待同步记录也不会丢失。
    @Scheduled(fixedDelayString = "${m1.jobs.receipt-delay-ms:10000}")
    public void syncReceipts() {
        if (notifications.isEmpty()) return;
        long cursor = 0;
        while (true) {
            var batch = store.pendingNotifications(cursor);
            if (batch.isEmpty()) return;
            var results = notifications.get().deliveryResults(NotifyContracts.Source.M1,
                    batch.stream().map(row -> key(row.reservationId(), row.type())).toList());
            for (var row : batch) {
                var result = results.get(key(row.reservationId(), row.type()));
                if (result != null && result.receiver() == row.studentId()) {
                    store.finishNotification(row.reservationId(), row.type(), result.sentAt(), result.error());
                }
                cursor = row.id();
            }
            if (batch.size() < 100) return;
        }
    }
}
