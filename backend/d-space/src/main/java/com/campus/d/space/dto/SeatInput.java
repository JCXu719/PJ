package com.campus.d.space.dto;

import com.campus.common.exception.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public record SeatInput(String seatNo, boolean hasFixedSocket, boolean hasTrackSocket) {

    private static final Set<String> FIELDS = Set.of("seatNo", "hasFixedSocket", "hasTrackSocket");

    public static SeatInput create(JsonNode body) {
        return parse(body, false, "");
    }

    public static SeatInput update(JsonNode body) {
        return parse(body, true, "");
    }

    public static List<SeatInput> batch(JsonNode body) {
        JsonNode seats = body.path("seats");
        if (body.size() != 1 || !seats.isArray() || seats.isEmpty() || seats.size() > 200) {
            throw ApiException.validation("seats", "请求只能包含 seats 数组，数量为 1～200");
        }
        List<SeatInput> items = new ArrayList<>(seats.size());
        for (int i = 0; i < seats.size(); i++) {
            items.add(parse(seats.get(i), false, "seats[" + i + "]."));
        }
        return List.copyOf(items);
    }

    private static SeatInput parse(JsonNode body, boolean full, String prefix) {
        body.fieldNames().forEachRemaining(field -> {
            if (!FIELDS.contains(field)) {
                throw ApiException.validation(prefix + field, "不允许提交该字段");
            }
        });
        String no = body.path("seatNo").textValue();
        if (no == null || no.isBlank() || no.codePointCount(0, no.length()) > 32) {
            throw ApiException.validation(prefix + "seatNo", "座位编号必须是非空白字符串且不超过 32 个字符");
        }
        return new SeatInput(no, socket(body, "hasFixedSocket", full, prefix),
                socket(body, "hasTrackSocket", full, prefix));
    }

    private static boolean socket(JsonNode body, String field, boolean full, String prefix) {
        if (!full && !body.has(field)) {
            return false;
        }
        JsonNode value = body.path(field);
        if (!value.isBoolean()) {
            throw ApiException.validation(prefix + field, "插座标记必须是布尔值");
        }
        return value.booleanValue();
    }
}
