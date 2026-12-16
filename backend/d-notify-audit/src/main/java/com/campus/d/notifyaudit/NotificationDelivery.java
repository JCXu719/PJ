package com.campus.d.notifyaudit;

import static com.campus.d.notifyaudit.NotifyService.id;
import static com.campus.d.notifyaudit.NotifySql.now;

import com.campus.d.rbac.service.AccountDirectory;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class NotificationDelivery {
    private final NotifySql sql;
    private final TransactionTemplate tx;
    private final AccountDirectory accounts;
    private final ObjectProvider<JavaMailSender> mail;
    private final String from;

    NotificationDelivery(NotifySql sql, TransactionTemplate tx, AccountDirectory accounts,
                         ObjectProvider<JavaMailSender> mail, @Value("${app.mail.from:}") String from) {
        this.sql = sql;
        this.tx = tx;
        this.accounts = accounts;
        this.mail = mail;
        this.from = from;
    }

    @Scheduled(fixedDelayString = "${app.mail.poll-ms:3000}")
    void deliver() {
        for (int i = 0; i < 20; i++) {
            if (!Boolean.TRUE.equals(tx.execute(status -> sendNext()))) {
                return;
            }
        }
    }

    private boolean sendNext() {
        var rows = sql.db().queryForList("""
                SELECT id,receiver_id,content FROM d_notification WHERE status='PENDING'
                ORDER BY created_at,id LIMIT 1 FOR UPDATE SKIP LOCKED
                """, Map.of());
        if (rows.isEmpty()) {
            return false;
        }
        var row = rows.get(0);
        var user = accounts.find(id(row, "receiver_id"));
        var sender = mail.getIfAvailable();
        String error = null;
        if (user == null || user.email() == null || user.email().isBlank()) {
            error = "接收用户没有有效邮箱";
        } else if (sender == null || from.isBlank()) {
            error = "邮件服务尚未配置";
        } else {
            var message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(user.email());
            message.setSubject("校园资源服务平台通知");
            message.setText((String) row.get("content"));
            try {
                sender.send(message);
            } catch (MailException failure) {
                error = "邮件服务发送失败";
            }
        }
        var at = now();
        sql.db().update("""
                UPDATE d_notification SET status=:status, error_message=:error, sent_at=:sent, updated_at=:now
                WHERE id=:id
                """, new MapSqlParameterSource("id", id(row, "id")).addValue("now", at)
                .addValue("status", error == null ? "SENT" : "FAILED").addValue("error", error)
                .addValue("sent", error == null ? at : null));
        return true;
    }
}
