package com.campus.d.notifyaudit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.campus.app.CampusResourceApplication;
import com.campus.m1.M1Notifications;
import com.campus.m1.M1ScheduledJobs;
import com.campus.m1.M1Store;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.annotation.Transactional;

// M1-008: exercise both business modules and MySQL, replacing only the timer and external SMTP transport.
@SpringBootTest(classes = CampusResourceApplication.class, properties = "app.mail.from=test@example.invalid")
@EnabledIfEnvironmentVariable(named = "M1_TEST_CONCURRENCY_DB", matches = "true")
@Transactional
class M1ReminderIntegrationTest {
    @Autowired JdbcTemplate db;
    @Autowired M1Store store;
    @Autowired M1ScheduledJobs jobs;
    @Autowired M1Notifications sync;
    @Autowired NotificationDelivery delivery;
    @MockBean TaskScheduler scheduler;
    @MockBean JavaMailSender mail;
    private long room;
    private long seat;
    private final LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0);

    @BeforeEach
    void fixture() {
        assertEquals("m1_concurrency_test", db.queryForObject("SELECT DATABASE()", String.class));
        db.update("INSERT INTO d_room(room_code,room_name,campus,room_type,capacity) "
                + "VALUES ('reminder-it','提醒测试','东区','CLASSROOM',101)");
        room = db.queryForObject("SELECT id FROM d_room WHERE room_code='reminder-it'", Long.class);
        db.update("INSERT INTO d_seat(room_id,seat_no) VALUES (?,'A007')", room);
        seat = db.queryForObject("SELECT id FROM d_seat WHERE room_id=?", Long.class, room);
    }

    private int count(String condition) {
        return db.queryForObject("SELECT COUNT(*) FROM m1_notification n JOIN m1_reservation r "
                + "ON n.reservation_id=r.id WHERE r.room_id=? AND " + condition, Integer.class, room);
    }

    @Test
    void drainsMoreThanOneBatchAndWaitsForActualDelivery() {
        // Synthetic overlapping rows stress pagination only, bypassing the booking endpoint.
        for (int i = 0; i < 101; i++) {
            store.insertReservation("remind-" + i, 101, room, seat, now.plusMinutes(8), now.plusHours(1));
        }
        jobs.processReminders();
        jobs.processReminders();
        sync.syncReceipts();
        assertEquals(101, count("n.status='PENDING' AND n.sent_at IS NULL AND n.content LIKE '%A007%'"));
        assertEquals(101, db.queryForObject("SELECT COUNT(*) FROM d_notification WHERE room_id=? "
                + "AND source_module='M1' AND notification_type='PRE_START'", Integer.class, room));
        for (int i = 0; i < 6; i++) delivery.deliver();
        sync.syncReceipts();
        assertEquals(101, count("n.status='SENT' AND n.sent_at IS NOT NULL"));
    }

    @Test
    void failedMailIsNotRetriedAndCancelledOrCheckedInRowsAreIgnored() {
        for (int i = 0; i < 3; i++) {
            long id = store.insertReservation("late-" + i, 101, room, seat, now.minusMinutes(11), now.plusHours(1));
            if (i == 1) store.markCheckedIn(id, now);
            if (i == 2) store.cancelReservation(id, "SYSTEM_ERROR", "测试", now, null);
        }
        doThrow(new MailSendException("simulated")).when(mail).send(any(SimpleMailMessage.class));
        jobs.processReminders();
        delivery.deliver();
        sync.syncReceipts();
        jobs.processReminders();
        assertEquals(1, count("1=1"));
        assertEquals(1, count("n.notification_type='NO_SHOW_REMINDER' AND n.status='FAILED' "
                + "AND n.sent_at IS NULL AND n.error_message IS NOT NULL"));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM d_notification WHERE room_id=?", Integer.class, room));
    }
}
