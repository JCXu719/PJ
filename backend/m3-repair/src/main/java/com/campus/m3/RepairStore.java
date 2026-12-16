package com.campus.m3;

import static com.campus.m3.RepairContracts.*;

import com.campus.common.exception.ApiException;
import com.campus.d.space.RepairSpaceDirectory;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AccountDirectory;
import com.campus.d.notifyaudit.AdminScope;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class RepairStore {
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    record Order(long id, String orderNo, long reporterId, long roomId, Long seatId,
                 String title, String category, String locationDetail, String description, Status status,
                 Long assigneeId, long acceptorId, String phase, int phaseSeq, LocalDateTime phaseStarted,
                 LocalDateTime deadline, int dispatchMinutes, int repairMinutes, int acceptanceMinutes,
                 int version, long revision, String resourceStatus, LocalDateTime createdAt,
                 LocalDateTime submittedAt, LocalDateTime completedAt) {}

    private static final String COLUMNS = """
            id,order_no,reporter_id,room_id,seat_id,title,category,location_detail,description,status,
            assignee_id,acceptor_id,phase,phase_seq,phase_started_at,deadline_at,dispatch_sla_minutes,
            repair_sla_minutes,acceptance_sla_minutes,version,resource_revision,resource_status,
            created_at,submitted_at,completed_at
            """;
    private final NamedParameterJdbcTemplate db;
    private final RepairSpaceDirectory spaces;
    private final AccountDirectory accounts;

    RepairStore(NamedParameterJdbcTemplate db, RepairSpaceDirectory spaces, AccountDirectory accounts) {
        this.db = db;
        this.spaces = spaces;
        this.accounts = accounts;
    }

    NamedParameterJdbcTemplate db() {
        return db;
    }

    RepairSpaceDirectory spaces() {
        return spaces;
    }

    AccountDirectory accounts() {
        return accounts;
    }

    Order order(long id, boolean lock) {
        var rows = db.query("SELECT " + COLUMNS + " FROM m3_repair_order WHERE id=:id" + (lock ? " FOR UPDATE" : ""),
                Map.of("id", id), (rs, n) -> map(rs));
        if (rows.isEmpty()) {
            throw ApiException.notFound("REPAIR_NOT_FOUND", "工单不存在");
        }
        return rows.get(0);
    }

    List<Order> orders(CurrentUser actor, String view, Status status, Long room, Long worker, int page, int size) {
        var where = new ArrayList<String>();
        var params = new MapSqlParameterSource("size", size).addValue("offset", (long) (page - 1) * size)
                .addValue("actor", actor.id());
        switch (view) {
            case "reported" -> where.add("reporter_id=:actor");
            case "assigned" -> {
                if (!actor.hasRole("MAINTENANCE_WORKER")) {
                    throw ApiException.forbidden();
                }
                where.add("assignee_id=:actor");
            }
            case "acceptance" -> {
                where.add("acceptor_id=:actor");
                where.add("(reporter_id=:actor OR " + scopeFilter(actor, params) + ")");
            }
            case "visible" -> {
                var own = new ArrayList<>(List.of("reporter_id=:actor"));
                if (actor.hasRole("MAINTENANCE_WORKER")) {
                    own.add("assignee_id=:actor");
                }
                own.add(scopeFilter(actor, params));
                where.add("(" + String.join(" OR ", own) + ")");
            }
            default -> throw ApiException.badRequest("INVALID_ARGUMENT", "工单视角不合法");
        }
        if (status != null) {
            where.add("status=:status");
            params.addValue("status", status.name());
        }
        if (room != null) {
            where.add("room_id=:room");
            params.addValue("room", room);
        }
        if (worker != null) {
            where.add("assignee_id=:worker");
            params.addValue("worker", worker);
        }
        return db.query("SELECT " + COLUMNS + " FROM m3_repair_order WHERE " + String.join(" AND ", where)
                + " ORDER BY created_at DESC,id DESC LIMIT :size OFFSET :offset", params, (rs, n) -> map(rs));
    }

    private String scopeFilter(CurrentUser actor, MapSqlParameterSource params) {
        if (!isAdmin(actor)) {
            return "1=0";
        }
        AdminScope scope = AdminScope.of(actor);
        if (scope.global()) {
            return "1=1";
        }
        var rooms = new java.util.LinkedHashSet<>(scope.rooms());
        if (!scope.departments().isEmpty()) {
            rooms.addAll(spaces.roomsForDepartments(scope.departments()));
        }
        if (rooms.isEmpty()) {
            return "1=0";
        }
        params.addValue("authorizedRooms", rooms);
        return "room_id IN (:authorizedRooms)";
    }

    private static Order map(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Order(r.getLong("id"), r.getString("order_no"), r.getLong("reporter_id"), r.getLong("room_id"),
                r.getObject("seat_id", Long.class), r.getString("title"), r.getString("category"),
                r.getString("location_detail"), r.getString("description"), Status.valueOf(r.getString("status")),
                r.getObject("assignee_id", Long.class), r.getLong("acceptor_id"), r.getString("phase"),
                r.getInt("phase_seq"), r.getObject("phase_started_at", LocalDateTime.class),
                r.getObject("deadline_at", LocalDateTime.class), r.getInt("dispatch_sla_minutes"),
                r.getInt("repair_sla_minutes"), r.getInt("acceptance_sla_minutes"), r.getInt("version"),
                r.getLong("resource_revision"), r.getString("resource_status"),
                r.getObject("created_at", LocalDateTime.class), r.getObject("submitted_at", LocalDateTime.class),
                r.getObject("completed_at", LocalDateTime.class));
    }

    static LocalDateTime now() {
        return LocalDateTime.now(ZONE).withNano(0);
    }

    private static Object date(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.atZone(ZONE).toOffsetDateTime();
    }

    static boolean isAdmin(CurrentUser user) {
        return user.hasRole("OPERATION_ADMIN") || user.hasRole("SUPER_ADMIN");
    }

    boolean manages(CurrentUser user, long roomId) {
        if (!isAdmin(user)) {
            return false;
        }
        var room = spaces.room(roomId);
        return AdminScope.of(user).includes(roomId, room == null ? null : room.departmentId());
    }

    void requireRead(CurrentUser user, Order order) {
        if (user.id() != order.reporterId() && !canHandle(user, order)) {
            throw ApiException.notFound("REPAIR_NOT_FOUND", "工单不存在");
        }
    }

    boolean canHandle(CurrentUser user, Order order) {
        return user.hasRole("MAINTENANCE_WORKER") && user.id().equals(order.assigneeId())
                || manages(user, order.roomId());
    }

    String name(Long id) {
        var account = id == null ? null : accounts.find(id);
        return account == null ? null : account.name();
    }

    Map<String, Object> view(Order order, boolean detail) {
        var room = spaces.room(order.roomId());
        var response = new LinkedHashMap<String, Object>();
        response.put("id", order.id());
        response.put("code", order.orderNo());
        response.put("roomId", order.roomId());
        response.put("roomName", room == null ? Long.toString(order.roomId()) : room.roomName());
        response.put("seatId", order.seatId());
        response.put("reporterId", order.reporterId());
        response.put("reporterName", name(order.reporterId()));
        response.put("workerId", order.assigneeId());
        response.put("workerName", name(order.assigneeId()));
        response.put("acceptorId", order.acceptorId());
        response.put("title", order.title());
        response.put("category", order.category());
        response.put("location", order.locationDetail());
        response.put("description", order.description());
        response.put("status", order.status());
        response.put("resourceStatus", order.resourceStatus());
        response.put("createdAt", date(order.createdAt()));
        response.put("deadline", date(order.deadline()));
        response.put("completedAt", date(order.submittedAt()));
        response.put("acceptedAt", date(order.completedAt()));
        response.put("version", order.version());
        var params = Map.of("id", order.id(), "phase", order.phaseSeq());
        response.put("escalated", db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM m3_repair_escalation WHERE order_id=:id AND phase_seq=:phase)
                """, params, Boolean.class));
        var evaluations = db.queryForList("SELECT score,comment FROM m3_repair_evaluation WHERE order_id=:id", params);
        response.put("evaluation", evaluations.isEmpty() ? null : evaluations.get(0));
        if (detail) {
            response.put("timeline", db.query("""
                    SELECT action,operator_id,detail,created_at FROM m3_repair_log WHERE order_id=:id ORDER BY created_at,id
                    """, params, (rs, index) -> {
                var event = new LinkedHashMap<String, Object>();
                event.put("action", rs.getString("action"));
                event.put("actor", rs.getObject("operator_id") == null ? "系统" : name(rs.getLong("operator_id")));
                event.put("note", rs.getString("detail"));
                event.put("time", date(rs.getObject("created_at", LocalDateTime.class)));
                return event;
            }));
            response.put("attachments", db.queryForList("""
                    SELECT id,stage,mime_type AS mimeType FROM m3_repair_attachment WHERE order_id=:id AND status='BOUND'
                    ORDER BY id
                    """, params));
        }
        return response;
    }
}
