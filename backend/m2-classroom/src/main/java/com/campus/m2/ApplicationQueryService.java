package com.campus.m2;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.HashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ApplicationQueryService {
    private static final Map<String, String> RESOURCE = Map.of(
            "未占用", "UNOCCUPIED", "占用处理中", "OCCUPYING", "已占用", "OCCUPIED",
            "释放处理中", "RELEASING", "已释放", "RELEASED", "同步失败", "SYNC_FAILED");
    private static final Map<String, String> TASK = Map.of(
            "未开始", "WAITING", "待处理", "PENDING", "已通过", "APPROVED", "已驳回", "REJECTED", "已关闭", "CLOSED");
    private final ApplicationQueryMapper mapper;

    public ApplicationQueryService(ApplicationQueryMapper mapper) {
        this.mapper = mapper;
    }

    public PageResponse<Map<String, Object>> list(ApplicationQuery query) {
        var rows = mapper.find(query, null).stream().map(this::formatApplication).toList();
        return new PageResponse<>(rows, query.page(), query.size(), mapper.count(query));
    }

    public Map<String, Object> detail(ApplicationQuery query, long id) {
        var rows = mapper.find(query, id);
        if (rows.isEmpty()) throw ApiException.notFound("M2_APPLICATION_NOT_FOUND", "申请不存在");
        var row = formatApplication(rows.get(0));
        var tasks = mapper.tasks(id).stream().map(HashMap::new).toList();
        tasks.forEach(task -> {
            task.compute("status", (key, value) -> TASK.get(value));
            task.putIfAbsent("opinion", null);
            times(task, "activatedAt", "actedAt");
        });
        row.put("approvalTasks", tasks);
        return row;
    }

    private Map<String, Object> formatApplication(Map<String, Object> source) {
        // Keep MyBatis session cache entries in database format for repeated reads.
        Map<String, Object> row = new HashMap<>(source);
        row.putIfAbsent("currentStepNo", null);
        row.compute("resourceStatus", (key, value) -> RESOURCE.get(value));
        row.compute("status", (key, value) -> ApplicationQuery.STATES.entrySet().stream()
                .filter(entry -> entry.getValue().equals(value)).findFirst().orElseThrow().getKey());
        times(row, "startAt", "endAt", "deadlineAt", "createdAt", "updatedAt");
        return row;
    }

    private void times(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            Object value = row.get(key);
            if (value == null) {
                row.put(key, null);
                continue;
            }
            LocalDateTime time = value instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) value;
            row.put(key, time.atZone(ZoneId.of("Asia/Shanghai")).toOffsetDateTime());
        }
    }
}
