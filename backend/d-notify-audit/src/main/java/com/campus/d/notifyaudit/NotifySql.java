package com.campus.d.notifyaudit;

import static com.campus.d.notifyaudit.NotifyContracts.*;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class NotifySql {
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final NamedParameterJdbcTemplate db;

    NotifySql(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    NamedParameterJdbcTemplate db() {
        return db;
    }

    PageResponse<Map<String, Object>> search(boolean audit, Filter filter, AdminScope scope, Long ownReceiver) {
        if (filter.page() < 1 || filter.size() < 1 || filter.size() > 100
                || (filter.createdFrom() != null && filter.createdTo() != null
                && !filter.createdFrom().isBefore(filter.createdTo()))) {
            throw ApiException.badRequest("INVALID_ARGUMENT", "时间范围或分页参数不合法");
        }
        var p = new MapSqlParameterSource();
        var terms = new ArrayList<String>();
        if (ownReceiver != null) {
            condition(terms, p, "receiver_id", "=", ownReceiver);
        } else if (!scope.global()) {
            var allowed = new ArrayList<String>();
            if (!scope.rooms().isEmpty()) {
                allowed.add("room_id IN (:allowedRooms)");
                p.addValue("allowedRooms", scope.rooms());
            }
            if (!scope.departments().isEmpty()) {
                allowed.add("department_id IN (:allowedDepartments)");
                p.addValue("allowedDepartments", scope.departments());
            }
            terms.add(allowed.isEmpty() ? "1=0" : "(" + String.join(" OR ", allowed) + ")");
        }
        condition(terms, p, "source_module", "=", filter.sourceModule() == null ? null : filter.sourceModule().name());
        condition(terms, p, "business_type", "=", filter.businessType() == null ? null : filter.businessType().name());
        condition(terms, p, "business_id", "=", filter.businessId());
        condition(terms, p, "room_id", "=", filter.roomId());
        condition(terms, p, "department_id", "=", filter.departmentId());
        if (audit) {
            condition(terms, p, "operator_id", "=", filter.operatorId());
            condition(terms, p, "result", "=", filter.result());
        } else {
            condition(terms, p, "receiver_id", "=", filter.receiverId());
            condition(terms, p, "status", "=", filter.status());
        }
        condition(terms, p, "created_at", ">=", local(filter.createdFrom()));
        condition(terms, p, "created_at", "<", local(filter.createdTo()));
        String table = audit ? "d_audit_log" : "d_notification";
        String where = terms.isEmpty() ? "" : " WHERE " + String.join(" AND ", terms);
        long total = db.queryForObject("SELECT COUNT(*) FROM " + table + where, p, Long.class);
        p.addValue("size", filter.size()).addValue("offset", (long) (filter.page() - 1) * filter.size());
        String columns = ownReceiver == null ? "*" : "id,source_module,business_type,business_id,notification_type,content,status,created_at,sent_at";
        var rows = db.queryForList("SELECT " + columns + " FROM " + table + where
                + " ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :offset", p).stream()
                .map(row -> apiRecord(row, audit)).toList();
        return new PageResponse<>(rows, filter.page(), filter.size(), total);
    }

    private static void condition(List<String> terms, MapSqlParameterSource params, String column, String op, Object value) {
        if (value != null) {
            String name = "param" + terms.size();
            terms.add(column + " " + op + " :" + name);
            params.addValue(name, value);
        }
    }

    static Map<String, Object> apiRecord(Map<String, Object> row, boolean audit) {
        var view = new LinkedHashMap<String, Object>();
        row.forEach((key, value) -> {
            if (value != null) {
                String[] words = key.toLowerCase(java.util.Locale.ROOT).split("_");
                var name = new StringBuilder(words[0]);
                for (int i = 1; i < words.length; i++) {
                    name.append(Character.toUpperCase(words[i].charAt(0))).append(words[i].substring(1));
                }
                if (value instanceof Timestamp timestamp) {
                    value = stamp(timestamp.toLocalDateTime());
                } else if (value instanceof LocalDateTime dateTime) {
                    value = stamp(dateTime);
                }
                view.put(name.toString(), value);
            }
        });
        if (audit) {
            view.put("occurredAt", view.get("createdAt"));
        }
        return view;
    }

    static LocalDateTime now() {
        return LocalDateTime.now(ZONE).withNano(0);
    }

    static LocalDateTime local(OffsetDateTime value) {
        return value == null ? null : value.atZoneSameInstant(ZONE).toLocalDateTime();
    }

    static OffsetDateTime stamp(LocalDateTime value) {
        return value.atZone(ZONE).toOffsetDateTime();
    }
}
