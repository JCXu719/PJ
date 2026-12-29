package com.campus.m2;

import com.campus.d.notifyaudit.NotifyContracts.Audit;
import com.campus.d.notifyaudit.NotifyContracts.Notification;
import com.campus.d.notifyaudit.NotifyService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EventDelivery {
    private final JdbcTemplate db;
    private final NotifyService service;
    private final ApplicationEvents events;
    private final ObjectMapper json;

    public EventDelivery(JdbcTemplate db, NotifyService service, ApplicationEvents events, ObjectMapper json) {
        this.db = db;
        this.service = service;
        this.events = events;
        this.json = json;
    }

    private static final String DUE = """
            ((status IN ('待投递','投递失败') AND next_retry_at<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
             OR (status='投递中' AND lease_until<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())))
            """;

    @Scheduled(fixedDelayString = "${m2.delivery.delay:15000}")
    public void deliver() {
        db.query("SELECT id,target_service,payload,retry_count FROM m2_event_outbox WHERE application_id IS NOT NULL AND "
                + DUE + " ORDER BY id LIMIT 50", (r, i) -> new Event(r.getLong(1), r.getString(2),
                r.getString(3), r.getInt(4))).forEach(this::send);
    }

    private record Event(long id, String target, String payload, int retries) {}

    private void send(Event event) {
        int attempt = event.retries() + 1;
        if (db.update("""
                UPDATE m2_event_outbox SET status='投递中',lease_until=DATE_ADD(TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),INTERVAL 2 MINUTE),
                retry_count=retry_count+1,updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=? AND retry_count=? AND
                """ + DUE, event.id(), event.retries()) != 1) return;
        String failure = null;
        Integer delay = null;
        try {
            if ("审计服务".equals(event.target())) {
                service.append(json.readValue(event.payload(), Audit.class));
            } else {
                var request = json.readValue(event.payload(), Notification.class);
                if (request.receiverIds().size() == 1 && events.stillNeeded(request.businessId(),
                        request.notificationType(), request.receiverIds().get(0))) service.submit(request);
                else failure = "通知已失效或授权已变更";
            }
        } catch (JsonProcessingException invalid) {
            failure = "事件格式错误，需人工处理";
        } catch (RuntimeException unavailable) {
            failure = "公共服务接收失败";
            delay = Math.min(3600, 15 << Math.min(attempt, 8));
        }
        db.update("""
                UPDATE m2_event_outbox SET status=?,last_error=?,lease_until=NULL,
                  next_retry_at=TIMESTAMPADD(SECOND,?,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())),updated_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())
                WHERE id=? AND status='投递中' AND retry_count=?
                """, failure == null ? "已接收" : "投递失败", failure, delay, event.id(), attempt);
    }
}
