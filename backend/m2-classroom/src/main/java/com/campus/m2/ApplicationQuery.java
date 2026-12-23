package com.campus.m2;

import com.campus.common.exception.ApiException;
import java.time.*;
import java.util.*;

public record ApplicationQuery(Long owner, boolean global, Set<Long> departments, Set<Long> rooms,
                               String status, Long roomId, LocalDateTime from, LocalDateTime to,
                               int page, int size) {
    public record Grant(String role, String scope, Long ref) {}

    static final Map<String, String> STATES = Map.of(
            "PENDING_APPROVAL", "待审批", "RESOURCE_CONFIRMING", "资源确认中",
            "APPROVED", "已批准", "REJECTED", "已驳回", "CANCELLED", "已撤销",
            "EXPIRED", "超时撤销", "RESOURCE_CONFLICT", "资源冲突", "ENDED", "已结束");

    public static ApplicationQuery of(long user, List<Grant> grants, Map<String, String> params, boolean detail) {
        String view = params.getOrDefault("view", "mine");
        if (!Set.of("mine", "approval").contains(view)) throw ApiException.validation("view", "查询范围无效");
        Long owner = null;
        boolean global = false;
        Set<Long> departments = new HashSet<>();
        Set<Long> rooms = new HashSet<>();
        for (Grant g : grants) {
            if ((detail || view.equals("mine")) && "TEACHER".equals(g.role())) owner = user;
            if (!detail && view.equals("mine")) continue;
            boolean department = "DEPARTMENT_APPROVER".equals(g.role());
            if (!department && !"CLASSROOM_ADMIN".equals(g.role())) continue;
            if ("GLOBAL".equals(g.scope()) && g.ref() == null) global = true;
            if (g.ref() == null || g.ref() <= 0) continue;
            if (department && "DEPARTMENT".equals(g.scope())) departments.add(g.ref());
            if (!department && "ROOM".equals(g.scope())) rooms.add(g.ref());
        }
        if (owner == null && !global && departments.isEmpty() && rooms.isEmpty()) throw ApiException.forbidden();
        String status = params.get("status");
        if (status != null && !STATES.containsKey(status)) throw ApiException.validation("status", "申请状态无效");
        LocalDateTime from = time(params, "from"), to = time(params, "to");
        if (from != null && to != null && !from.isBefore(to)) throw ApiException.validation("to", "结束须晚于开始");
        long page = positive(params.getOrDefault("page", "1"), "page");
        long size = positive(params.getOrDefault("size", "20"), "size");
        if (page > Integer.MAX_VALUE) throw ApiException.validation("page", "页码过大");
        if (size > 100) throw ApiException.validation("size", "每页最多 100 条");
        return new ApplicationQuery(owner, global, departments, rooms, status == null ? null : STATES.get(status),
                params.containsKey("roomId") ? positive(params.get("roomId"), "roomId") : null,
                from, to, (int) page, (int) size);
    }

    public long getOffset() { return (page - 1L) * size; }

    public static long positive(String value, String key) {
        if (value.matches("[1-9][0-9]{0,18}")) {
            try { return Long.parseLong(value); }
            catch (NumberFormatException ignored) { /* 超出 BIGINT */ }
        }
        throw ApiException.validation(key, "须为正整数");
    }

    private static LocalDateTime time(Map<String, String> params, String key) {
        if (!params.containsKey(key)) return null;
        try {
            return OffsetDateTime.parse(params.get(key)).atZoneSameInstant(ZoneId.of("Asia/Shanghai")).toLocalDateTime();
        } catch (DateTimeException ex) {
            throw ApiException.validation(key, "请使用带时区的日期时间");
        }
    }
}
