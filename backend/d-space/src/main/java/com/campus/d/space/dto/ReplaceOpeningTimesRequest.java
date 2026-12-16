package com.campus.d.space.dto;

import com.campus.common.exception.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public record ReplaceOpeningTimesRequest(List<OpeningTimeSlotInput> slots) {

    private static final Set<String> FIELDS = Set.of("weekday", "openTime", "closeTime", "isEnabled");
    private static final Pattern TIME = Pattern.compile("(?:[01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]");

    public ReplaceOpeningTimesRequest {
        slots = List.copyOf(slots);
    }

    public static ReplaceOpeningTimesRequest parse(JsonNode body) {
        JsonNode slots = body.path("slots");
        if (!body.isObject() || body.size() != 1 || !slots.isArray()) {
            throw ApiException.validation("slots", "请求只能包含 slots 数组");
        }
        List<OpeningTimeSlotInput> result = new ArrayList<>(slots.size());
        for (int i = 0; i < slots.size(); i++) {
            JsonNode slot = slots.get(i);
            String path = "slots[" + i + "]";
            if (!slot.isObject()) {
                throw ApiException.validation(path, "时段必须是对象");
            }
            slot.fieldNames().forEachRemaining(field -> {
                if (!FIELDS.contains(field)) {
                    throw ApiException.validation(path + "." + field, "不允许提交该字段");
                }
            });
            JsonNode day = slot.path("weekday");
            if (!day.isIntegralNumber() || !day.canConvertToInt() || day.intValue() < 1 || day.intValue() > 7) {
                throw ApiException.validation(path + ".weekday", "星期必须是 1～7 的整数");
            }
            if (slot.has("isEnabled") && !slot.get("isEnabled").isBoolean()) {
                throw ApiException.validation(path + ".isEnabled", "启用标记必须是布尔值");
            }
            result.add(new OpeningTimeSlotInput(day.intValue(), time(slot, path, "openTime"),
                    time(slot, path, "closeTime"), !slot.has("isEnabled") || slot.get("isEnabled").booleanValue()));
        }
        return new ReplaceOpeningTimesRequest(result);
    }

    private static LocalTime time(JsonNode slot, String path, String field) {
        String value = slot.path(field).textValue();
        if (value == null || !TIME.matcher(value).matches()) {
            throw ApiException.validation(path + "." + field, "时间格式必须为 HH:mm:ss");
        }
        return LocalTime.parse(value);
    }
}
