package com.campus.m1;

import static com.campus.m1.M1Contracts.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class M1Store {

    private final NamedParameterJdbcTemplate jdbc;

    public M1Store(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public ReservationRow findReservationById(long id, boolean forUpdate) {
        String sql = "SELECT * FROM m1_reservation WHERE id = :id" + (forUpdate ? " FOR UPDATE" : "");
        var list = jdbc.query(sql, new MapSqlParameterSource("id", id), M1Store::mapReservation);
        return list.isEmpty() ? null : list.get(0);
    }

    public ReservationRow findReservationByRequestKey(String requestKey) {
        var list = jdbc.query(
                "SELECT * FROM m1_reservation WHERE request_key = :key",
                new MapSqlParameterSource("key", requestKey),
                M1Store::mapReservation);
        return list.isEmpty() ? null : list.get(0);
    }

    public List<ConstraintRow> lockOverlappingConstraints(long roomId, long seatId, LocalDateTime start, LocalDateTime end) {
        return jdbc.query("""
                SELECT id, room_id, seat_id, source_module, source_id, source_version, start_time, end_time, status
                FROM m1_seat_constraint
                WHERE room_id = :roomId
                  AND status = 'ACTIVE'
                  AND (seat_id = :seatId OR seat_id IS NULL)
                  AND start_time < :end
                  AND (end_time IS NULL OR end_time > :start)
                FOR UPDATE
                """,
                new MapSqlParameterSource()
                        .addValue("roomId", roomId)
                        .addValue("seatId", seatId)
                        .addValue("start", start)
                        .addValue("end", end),
                M1Store::mapConstraint);
    }

    public List<ReservationRow> lockOverlappingStudentReservations(long studentId, LocalDateTime start, LocalDateTime end) {
        return jdbc.query("""
                SELECT * FROM m1_reservation
                WHERE student_id = :studentId
                  AND status IN ('PENDING_CHECKIN', 'CHECKED_IN')
                  AND start_time < :end
                  AND end_time > :start
                FOR UPDATE
                """,
                new MapSqlParameterSource()
                        .addValue("studentId", studentId)
                        .addValue("start", start)
                        .addValue("end", end),
                M1Store::mapReservation);
    }

    public long insertReservation(
            String requestKey, long studentId, long roomId, long seatId,
            LocalDateTime startTime, LocalDateTime endTime) {
        var holder = new GeneratedKeyHolder();
        jdbc.update("""
                INSERT INTO m1_reservation(request_key, student_id, room_id, seat_id, start_time, end_time, status)
                VALUES (:key, :studentId, :roomId, :seatId, :start, :end, 'PENDING_CHECKIN')
                """,
                new MapSqlParameterSource()
                        .addValue("key", requestKey)
                        .addValue("studentId", studentId)
                        .addValue("roomId", roomId)
                        .addValue("seatId", seatId)
                        .addValue("start", startTime)
                        .addValue("end", endTime),
                holder, new String[]{"id"});
        return holder.getKey().longValue();
    }

    public void insertSeatConstraint(
            long roomId, Long seatId, String sourceModule, String sourceId,
            LocalDateTime startTime, LocalDateTime endTime) {
        jdbc.update("""
                INSERT INTO m1_seat_constraint(room_id, seat_id, source_module, source_id, source_version, start_time, end_time, status)
                VALUES (:roomId, :seatId, :module, :sourceId, 1, :start, :end, 'ACTIVE')
                """,
                new MapSqlParameterSource()
                        .addValue("roomId", roomId)
                        .addValue("seatId", seatId)
                        .addValue("module", sourceModule)
                        .addValue("sourceId", sourceId)
                        .addValue("start", startTime)
                        .addValue("end", endTime));
    }

    public int releaseConstraint(String sourceModule, String sourceId, LocalDateTime releasedAt, String releaseReason) {
        return jdbc.update("""
                UPDATE m1_seat_constraint
                SET status = 'RELEASED', released_at = :at, release_reason = :reason
                WHERE source_module = :module AND source_id = :sourceId AND status = 'ACTIVE'
                """,
                new MapSqlParameterSource()
                        .addValue("at", releasedAt)
                        .addValue("reason", releaseReason)
                        .addValue("module", sourceModule)
                        .addValue("sourceId", sourceId));
    }

    public int cancelReservation(
            long id, String cancelReason, String cancelRemark, LocalDateTime cancelledAt, Long cancelledBy) {
        return jdbc.update("""
                UPDATE m1_reservation
                SET status = 'CANCELLED', cancel_reason = :reason, cancel_remark = :remark,
                    cancelled_at = :at, cancelled_by = :by
                WHERE id = :id AND status IN ('PENDING_CHECKIN', 'CHECKED_IN')
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("reason", cancelReason)
                        .addValue("remark", cancelRemark)
                        .addValue("at", cancelledAt)
                        .addValue("by", cancelledBy));
    }

    public int markCheckedIn(long id, LocalDateTime checkedInAt) {
        return jdbc.update("""
                UPDATE m1_reservation
                SET status = 'CHECKED_IN', checked_in_at = :at
                WHERE id = :id AND status = 'PENDING_CHECKIN'
                """,
                new MapSqlParameterSource().addValue("id", id).addValue("at", checkedInAt));
    }

    public List<ConstraintRow> findActiveConstraintsInRange(LocalDateTime start, LocalDateTime end, Long roomId) {
        var params = new MapSqlParameterSource().addValue("start", start).addValue("end", end);
        StringBuilder sql = new StringBuilder("""
                SELECT id, room_id, seat_id, source_module, source_id, source_version, start_time, end_time, status
                FROM m1_seat_constraint
                WHERE status = 'ACTIVE'
                  AND start_time < :end
                  AND (end_time IS NULL OR end_time > :start)
                """);
        if (roomId != null) {
            sql.append(" AND room_id = :roomId");
            params.addValue("roomId", roomId);
        }
        return jdbc.query(sql.toString(), params, M1Store::mapConstraint);
    }

    public List<ReservationRow> queryReservations(
            Long studentId, Set<Long> allowedRoomIds, Long roomId, String status,
            LocalDate date, LocalDate dateFrom, LocalDate dateTo, int page, int size) {
        var params = new MapSqlParameterSource();
        String where = buildReservationWhere(params, studentId, allowedRoomIds, roomId, status, date, dateFrom, dateTo);
        params.addValue("limit", size).addValue("offset", (page - 1) * size);
        return jdbc.query(
                "SELECT * FROM m1_reservation " + where + " ORDER BY start_time DESC, id DESC LIMIT :limit OFFSET :offset",
                params, M1Store::mapReservation);
    }

    public long countReservations(
            Long studentId, Set<Long> allowedRoomIds, Long roomId, String status,
            LocalDate date, LocalDate dateFrom, LocalDate dateTo) {
        var params = new MapSqlParameterSource();
        String where = buildReservationWhere(params, studentId, allowedRoomIds, roomId, status, date, dateFrom, dateTo);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM m1_reservation " + where, params, Long.class);
        return total == null ? 0L : total;
    }

    private String buildReservationWhere(
            MapSqlParameterSource params, Long studentId, Set<Long> allowedRoomIds, Long roomId, String status,
            LocalDate date, LocalDate dateFrom, LocalDate dateTo) {
        StringBuilder where = new StringBuilder("WHERE 1=1");
        if (studentId != null) {
            where.append(" AND student_id = :studentId");
            params.addValue("studentId", studentId);
        }
        if (allowedRoomIds != null) {
            if (allowedRoomIds.isEmpty()) {
                where.append(" AND 1=0");
            } else {
                where.append(" AND room_id IN (:allowedRoomIds)");
                params.addValue("allowedRoomIds", allowedRoomIds);
            }
        }
        if (roomId != null) {
            where.append(" AND room_id = :roomId");
            params.addValue("roomId", roomId);
        }
        if (status != null && !status.isBlank()) {
            if ("NO_SHOW".equals(status)) {
                where.append(" AND status = 'CANCELLED' AND cancel_reason = 'NO_SHOW'");
            } else if ("CANCELLED".equals(status)) {
                where.append(" AND status = 'CANCELLED' AND (cancel_reason IS NULL OR cancel_reason <> 'NO_SHOW')");
            } else {
                where.append(" AND status = :status");
                params.addValue("status", status);
            }
        }
        if (date != null) {
            where.append(" AND start_time >= :dayStart AND start_time < :dayEnd");
            params.addValue("dayStart", date.atStartOfDay()).addValue("dayEnd", date.plusDays(1).atStartOfDay());
        } else {
            if (dateFrom != null) {
                where.append(" AND start_time >= :fromStart");
                params.addValue("fromStart", dateFrom.atStartOfDay());
            }
            if (dateTo != null) {
                where.append(" AND start_time < :toEnd");
                params.addValue("toEnd", dateTo.plusDays(1).atStartOfDay());
            }
        }
        return where.toString();
    }

    public int countWeeklyStudentCancels(long studentId, LocalDateTime weekStart, LocalDateTime weekEnd) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM m1_reservation
                WHERE student_id = :studentId
                  AND status = 'CANCELLED'
                  AND cancel_reason = 'STUDENT_CANCEL'
                  AND cancelled_at >= :start AND cancelled_at < :end
                """,
                new MapSqlParameterSource()
                        .addValue("studentId", studentId)
                        .addValue("start", weekStart)
                        .addValue("end", weekEnd),
                Integer.class);
        return count == null ? 0 : count;
    }

    public int countMonthlyValidViolations(long studentId, LocalDateTime monthStart, LocalDateTime monthEnd) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM m1_violation
                WHERE student_id = :studentId
                  AND status = 'VALID'
                  AND occurred_at >= :start AND occurred_at < :end
                """,
                new MapSqlParameterSource()
                        .addValue("studentId", studentId)
                        .addValue("start", monthStart)
                        .addValue("end", monthEnd),
                Integer.class);
        return count == null ? 0 : count;
    }

    public List<RestrictionRow> findActiveRestrictions(long studentId, LocalDateTime now) {
        return jdbc.query("""
                SELECT id, student_id, restriction_type, period_start, trigger_reservation_id, start_time, end_time, status
                FROM m1_booking_restriction
                WHERE student_id = :studentId AND status = 'ACTIVE' AND end_time > :now
                ORDER BY end_time DESC
                """,
                new MapSqlParameterSource().addValue("studentId", studentId).addValue("now", now),
                M1Store::mapRestriction);
    }

    public void upsertRestriction(
            long studentId, String restrictionType, LocalDate periodStart,
            long triggerReservationId, LocalDateTime startTime, LocalDateTime endTime) {
        jdbc.update("""
                INSERT INTO m1_booking_restriction(
                    student_id, restriction_type, period_start, trigger_reservation_id, start_time, end_time, status)
                VALUES (:studentId, :type, :periodStart, :triggerId, :start, :end, 'ACTIVE')
                ON DUPLICATE KEY UPDATE id = id
                """,
                new MapSqlParameterSource()
                        .addValue("studentId", studentId)
                        .addValue("type", restrictionType)
                        .addValue("periodStart", periodStart)
                        .addValue("triggerId", triggerReservationId)
                        .addValue("start", startTime)
                        .addValue("end", endTime));
    }

    public String getOrCreateCheckinCode(long roomId, LocalDateTime validFrom, String candidateCode) {
        jdbc.update("""
                INSERT IGNORE INTO m1_room_checkin_code(room_id, valid_from, code_value)
                VALUES (:roomId, :validFrom, :code)
                """,
                new MapSqlParameterSource()
                        .addValue("roomId", roomId)
                        .addValue("validFrom", validFrom)
                        .addValue("code", candidateCode));
        return findCheckinCode(roomId, validFrom);
    }

    public String findCheckinCode(long roomId, LocalDateTime validFrom) {
        var list = jdbc.queryForList("""
                SELECT code_value FROM m1_room_checkin_code
                WHERE room_id = :roomId AND valid_from = :validFrom
                """,
                new MapSqlParameterSource().addValue("roomId", roomId).addValue("validFrom", validFrom),
                String.class);
        return list.isEmpty() ? null : list.get(0);
    }

    public List<RoomStatRow> aggregateRoomStats(
            LocalDateTime start, LocalDateTime end, Set<Long> allowedRoomIds, Long roomId) {
        var params = new MapSqlParameterSource().addValue("start", start).addValue("end", end);
        StringBuilder sql = new StringBuilder("""
                SELECT room_id,
                       COUNT(*) AS total,
                       SUM(CASE WHEN status IN ('CHECKED_IN', 'COMPLETED') THEN 1 ELSE 0 END) AS checked_in,
                       SUM(CASE WHEN status = 'CANCELLED' AND (cancel_reason IS NULL OR cancel_reason <> 'NO_SHOW') THEN 1 ELSE 0 END) AS cancelled,
                       SUM(CASE WHEN status = 'CANCELLED' AND cancel_reason = 'NO_SHOW' THEN 1 ELSE 0 END) AS no_show
                FROM m1_reservation
                WHERE start_time >= :start AND start_time < :end
                """);
        if (allowedRoomIds != null) {
            if (allowedRoomIds.isEmpty()) {
                return List.of();
            }
            sql.append(" AND room_id IN (:allowedRoomIds)");
            params.addValue("allowedRoomIds", allowedRoomIds);
        }
        if (roomId != null) {
            sql.append(" AND room_id = :roomId");
            params.addValue("roomId", roomId);
        }
        sql.append(" GROUP BY room_id ORDER BY room_id ASC");
        return jdbc.query(sql.toString(), params, (rs, i) -> new RoomStatRow(
                rs.getLong("room_id"),
                rs.getLong("total"),
                rs.getLong("checked_in"),
                rs.getLong("cancelled"),
                rs.getLong("no_show")));
    }

    public List<ViolationRow> queryViolations(Long studentId, String status, Set<Long> rooms, int page, int size) {
        var params = new MapSqlParameterSource();
        String where = buildViolationWhere(params, studentId, status, rooms);
        params.addValue("limit", size).addValue("offset", (page - 1) * size);
        return jdbc.query(
                "SELECT * FROM m1_violation " + where + " ORDER BY occurred_at DESC, id DESC LIMIT :limit OFFSET :offset",
                params, M1Store::mapViolation);
    }

    public long countViolations(Long studentId, String status, Set<Long> rooms) {
        var params = new MapSqlParameterSource();
        String where = buildViolationWhere(params, studentId, status, rooms);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM m1_violation " + where, params, Long.class);
        return total == null ? 0L : total;
    }

    public ViolationRow findViolationById(long id, boolean forUpdate) {
        String sql = "SELECT * FROM m1_violation WHERE id = :id" + (forUpdate ? " FOR UPDATE" : "");
        var list = jdbc.query(sql, new MapSqlParameterSource("id", id), M1Store::mapViolation);
        return list.isEmpty() ? null : list.get(0);
    }

    public int revokeViolation(long id, long correctedBy, LocalDateTime correctedAt, String reason) {
        return jdbc.update("""
                UPDATE m1_violation
                SET status = 'REVOKED', corrected_by = :by, corrected_at = :at, correction_reason = :reason
                WHERE id = :id AND status = 'VALID'
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("by", correctedBy)
                        .addValue("at", correctedAt)
                        .addValue("reason", reason));
    }

    public int revokeMonthlyRestriction(long studentId, LocalDate periodStart, long revokedBy, LocalDateTime revokedAt, String reason) {
        return jdbc.update("""
                UPDATE m1_booking_restriction
                SET status = 'REVOKED', revoked_by = :by, revoked_at = :at, revoke_reason = :reason
                WHERE student_id = :studentId AND restriction_type = 'MONTHLY_NO_SHOW'
                  AND period_start = :period AND status = 'ACTIVE'
                """,
                new MapSqlParameterSource()
                        .addValue("studentId", studentId)
                        .addValue("period", periodStart)
                        .addValue("by", revokedBy)
                        .addValue("at", revokedAt)
                        .addValue("reason", reason));
    }

    public void insertViolationIgnore(long reservationId, long studentId, LocalDateTime occurredAt) {
        jdbc.update("""
                INSERT IGNORE INTO m1_violation(reservation_id, student_id, violation_type, occurred_at, status)
                VALUES (:resId, :studentId, 'NO_SHOW', :at, 'VALID')
                """,
                new MapSqlParameterSource()
                        .addValue("resId", reservationId)
                        .addValue("studentId", studentId)
                        .addValue("at", occurredAt));
    }

    public List<ReservationRow> findTimedOutPending(LocalDateTime cutoff) {
        return jdbc.query("""
                SELECT * FROM m1_reservation
                WHERE status = 'PENDING_CHECKIN' AND start_time < :cutoff
                ORDER BY start_time ASC LIMIT 100
                """,
                new MapSqlParameterSource("cutoff", cutoff),
                M1Store::mapReservation);
    }

    public List<ReservationRow> reminderBatch(String type, LocalDateTime lower, LocalDateTime upper, long cursor) {
        return jdbc.query("""
                SELECT r.* FROM m1_reservation r
                WHERE r.status='PENDING_CHECKIN' AND r.start_time > :lower AND r.start_time <= :upper
                  AND r.id > :cursor AND NOT EXISTS (
                    SELECT 1 FROM m1_notification n WHERE n.reservation_id=r.id AND n.notification_type=:type)
                ORDER BY r.id LIMIT 100
                """, new MapSqlParameterSource("lower", lower).addValue("upper", upper)
                        .addValue("type", type).addValue("cursor", cursor), M1Store::mapReservation);
    }

    public int completeEndedCheckedIn(LocalDateTime now) {
        return jdbc.update("""
                UPDATE m1_reservation
                SET status = 'COMPLETED'
                WHERE status = 'CHECKED_IN' AND end_time <= :now
                """,
                new MapSqlParameterSource("now", now));
    }

    public int releaseEndedM1Constraints(LocalDateTime now) {
        return jdbc.update("""
                UPDATE m1_seat_constraint
                SET status = 'RELEASED', released_at = :now, release_reason = 'RESERVATION_COMPLETED'
                WHERE source_module = 'M1' AND status = 'ACTIVE' AND end_time <= :now
                """,
                new MapSqlParameterSource("now", now));
    }

    public boolean claimNotification(long reservationId, long studentId, String type,
            String content, LocalDateTime scheduledAt) {
        try {
            return jdbc.update("""
                    INSERT INTO m1_notification(reservation_id, student_id, notification_type, channel,
                        content, scheduled_at, status)
                    VALUES (:id, :student, :type, 'EMAIL', :content, :at, 'PENDING')
                    """, new MapSqlParameterSource("id", reservationId).addValue("student", studentId)
                            .addValue("type", type).addValue("content", content).addValue("at", scheduledAt)) == 1;
        } catch (DuplicateKeyException alreadyClaimed) {
            return false;
        }
    }

    record PendingNotification(long id, long reservationId, long studentId, String type) {}

    List<PendingNotification> pendingNotifications(long cursor) {
        return jdbc.query("""
                SELECT id,reservation_id,student_id,notification_type FROM m1_notification
                WHERE status='PENDING' AND id > :cursor ORDER BY id LIMIT 100
                """, new MapSqlParameterSource("cursor", cursor), (rs, index) -> new PendingNotification(
                        rs.getLong("id"), rs.getLong("reservation_id"), rs.getLong("student_id"),
                        rs.getString("notification_type")));
    }

    void finishNotification(long id, String type, LocalDateTime sent, String error) {
        String reason = error == null || error.isBlank() ? "邮件投递失败" : error;
        jdbc.update("""
                UPDATE m1_notification SET status=:status, sent_at=:sent, error_message=:error
                WHERE reservation_id=:id AND notification_type=:type AND status='PENDING'
                """, new MapSqlParameterSource("id", id).addValue("type", type).addValue("sent", sent)
                        .addValue("status", sent == null ? "FAILED" : "SENT")
                        .addValue("error", sent == null ? reason.substring(0, Math.min(255, reason.length())) : null));
    }

    public List<ReservationRow> lockActiveReservationsForResource(long roomId, Long seatId, LocalDateTime now) {
        var params = new MapSqlParameterSource().addValue("roomId", roomId).addValue("now", now);
        StringBuilder sql = new StringBuilder("""
                SELECT * FROM m1_reservation
                WHERE room_id = :roomId
                  AND status IN ('PENDING_CHECKIN', 'CHECKED_IN')
                  AND end_time > :now
                """);
        if (seatId != null) {
            sql.append(" AND seat_id = :seatId");
            params.addValue("seatId", seatId);
        }
        sql.append(" FOR UPDATE");
        return jdbc.query(sql.toString(), params, M1Store::mapReservation);
    }

    public List<ReservationRow> lockOverlappingRoomReservations(long roomId, LocalDateTime start, LocalDateTime end) {
        return jdbc.query("""
                SELECT * FROM m1_reservation
                WHERE room_id = :roomId
                  AND status IN ('PENDING_CHECKIN', 'CHECKED_IN')
                  AND start_time < :end
                  AND end_time > :start
                FOR UPDATE
                """,
                new MapSqlParameterSource().addValue("roomId", roomId).addValue("start", start).addValue("end", end),
                M1Store::mapReservation);
    }

    public void upsertM2Constraint(long roomId, String applicationId, LocalDateTime start, LocalDateTime end) {
        jdbc.update("""
                INSERT INTO m1_seat_constraint(room_id, seat_id, source_module, source_id, source_version, start_time, end_time, status)
                VALUES (:roomId, NULL, 'M2', :sourceId, 1, :start, :end, 'ACTIVE')
                ON DUPLICATE KEY UPDATE start_time = VALUES(start_time), end_time = VALUES(end_time),
                    status = 'ACTIVE', released_at = NULL, release_reason = NULL, source_version = source_version + 1
                """,
                new MapSqlParameterSource()
                        .addValue("roomId", roomId)
                        .addValue("sourceId", applicationId)
                        .addValue("start", start)
                        .addValue("end", end));
    }

    private String buildViolationWhere(MapSqlParameterSource params, Long studentId, String status, Set<Long> rooms) {
        StringBuilder where = new StringBuilder("WHERE 1=1");
        if (rooms != null) {
            if (rooms.isEmpty()) return "WHERE 1=0";
            where.append(" AND EXISTS (SELECT 1 FROM m1_reservation r"
                    + " WHERE r.id = m1_violation.reservation_id AND r.room_id IN (:rooms))");
            params.addValue("rooms", rooms);
        }
        if (studentId != null) {
            where.append(" AND student_id = :studentId");
            params.addValue("studentId", studentId);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND status = :status");
            params.addValue("status", status);
        }
        return where.toString();
    }

    private static ReservationRow mapReservation(ResultSet rs, int rowNum) throws SQLException {
        return new ReservationRow(
                rs.getLong("id"),
                rs.getString("request_key"),
                rs.getLong("student_id"),
                rs.getLong("room_id"),
                rs.getLong("seat_id"),
                toLocalDateTime(rs.getTimestamp("start_time")),
                toLocalDateTime(rs.getTimestamp("end_time")),
                rs.getString("status"),
                toLocalDateTime(rs.getTimestamp("checked_in_at")),
                rs.getString("cancel_reason"),
                rs.getString("cancel_remark"),
                toLocalDateTime(rs.getTimestamp("cancelled_at")),
                getNullableLong(rs, "cancelled_by"),
                toLocalDateTime(rs.getTimestamp("created_at")));
    }

    private static ConstraintRow mapConstraint(ResultSet rs, int rowNum) throws SQLException {
        return new ConstraintRow(
                rs.getLong("id"),
                rs.getLong("room_id"),
                getNullableLong(rs, "seat_id"),
                rs.getString("source_module"),
                rs.getString("source_id"),
                rs.getLong("source_version"),
                toLocalDateTime(rs.getTimestamp("start_time")),
                toLocalDateTime(rs.getTimestamp("end_time")),
                rs.getString("status"));
    }

    private static RestrictionRow mapRestriction(ResultSet rs, int rowNum) throws SQLException {
        return new RestrictionRow(
                rs.getLong("id"),
                rs.getLong("student_id"),
                rs.getString("restriction_type"),
                rs.getDate("period_start").toLocalDate(),
                rs.getLong("trigger_reservation_id"),
                toLocalDateTime(rs.getTimestamp("start_time")),
                toLocalDateTime(rs.getTimestamp("end_time")),
                rs.getString("status"));
    }

    private static ViolationRow mapViolation(ResultSet rs, int rowNum) throws SQLException {
        return new ViolationRow(
                rs.getLong("id"),
                rs.getLong("reservation_id"),
                rs.getLong("student_id"),
                rs.getString("violation_type"),
                toLocalDateTime(rs.getTimestamp("occurred_at")),
                rs.getString("status"),
                getNullableLong(rs, "corrected_by"),
                toLocalDateTime(rs.getTimestamp("corrected_at")),
                rs.getString("correction_reason"),
                toLocalDateTime(rs.getTimestamp("created_at")));
    }

    private static LocalDateTime toLocalDateTime(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }
}
