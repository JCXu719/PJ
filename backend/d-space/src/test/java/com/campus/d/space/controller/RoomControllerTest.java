package com.campus.d.space.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.common.exception.GlobalExceptionHandler;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.RoomType;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.OpeningTimeDTO;
import com.campus.d.space.dto.RoomDTO;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.dto.UpdateRoomRequest;
import com.campus.d.space.dto.SeatSummaryDTO;
import com.campus.d.space.mapper.RoomQuery;
import com.campus.d.space.service.RoomService;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class RoomControllerTest {

    private static final String ROOMS = "/api/v1/rooms";
    private static final String TOKEN = "Bearer test";
    @Mock private RoomService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var mapper = Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
        mvc = MockMvcBuilders.standaloneSetup(new RoomController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
                .build();
    }

    @Test
    void defaultsToPublicAndReturnsFlatPage() throws Exception {
        var query = new RoomQuery(null, null, null, RoomType.CLASSROOM, null, null, "101", 1, 20);
        when(service.list(TOKEN, ViewMode.PUBLIC, query)).thenReturn(new PageResponse<>(List.of(), 1, 20, 0));
        mvc.perform(get(ROOMS).header("Authorization", TOKEN).param("keyword", "101").param("roomType", "CLASSROOM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"?page=0", "?size=0", "?size=101", "?page=abc", "?viewMode=ANY",
            "?roomType=STUDY", "?status=BAD", "?floor=A", "?departmentId=foo", "/0", "/-1", "/bad", "/1?viewMode=X"})
    void rejectsInvalidParameters(String suffix) throws Exception {
        mvc.perform(get(ROOMS + suffix).header("Authorization", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"campus", "building", "keyword"})
    void rejectsLongFilter(String field) throws Exception {
        mvc.perform(get(ROOMS).header("Authorization", TOKEN)
                        .param(field, "楼".repeat(field.equals("keyword") ? 101 : 51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        verifyNoInteractions(service);
    }

    @Test
    void detailSerializesBeijingOffsetAndSecondPrecision() throws Exception {
        var now = OffsetDateTime.parse("2026-12-15T08:00:00+08:00");
        var slot = new OpeningTimeDTO(7L, 42L, 1, LocalTime.of(8, 0), LocalTime.NOON, false, now, now);
        var detail = new RoomDetailDTO(42L, "A", "自习室", "江湾", null, null, RoomType.OTHER_STUDY,
                2L, "计算机学院", 30, ResourceStatus.NORMAL, null, now, now,
                new SeatSummaryDTO(0, 0, 0, 0), List.of(slot));
        when(service.get(TOKEN, ViewMode.ADMIN, 42L)).thenReturn(detail);
        mvc.perform(get(ROOMS + "/42").header("Authorization", TOKEN).param("viewMode", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentName").value("计算机学院"))
                .andExpect(jsonPath("$.seatSummary.totalSeats").value(0))
                .andExpect(jsonPath("$.openingTimes[0].openTime").value("08:00:00"))
                .andExpect(jsonPath("$.openingTimes[0].isEnabled").value(false))
                .andExpect(jsonPath("$.createdAt").value("2026-12-15T08:00:00+08:00"));
    }

    @Test
    void preservesForbiddenAndMissingResponses() throws Exception {
        when(service.get(TOKEN, ViewMode.PUBLIC, 42L)).thenThrow(ApiException.forbidden())
                .thenThrow(ApiException.notFound("ROOM_NOT_FOUND", "未找到指定的空间记录"));
        mvc.perform(get(ROOMS + "/42").header("Authorization", TOKEN))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"));
        mvc.perform(get(ROOMS + "/42").header("Authorization", TOKEN))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"))
                .andExpect(jsonPath("$.path").value(ROOMS + "/42"));
    }

    private static final String CREATE = """
            {"roomCode":"A","roomName":"自习室","campus":"江湾","roomType":"CLASSROOM","capacity":30}
            """.trim();
    private static final String FULL = CREATE.substring(0, CREATE.length() - 1)
            + ",\"building\":null,\"floor\":null,\"departmentId\":null}";

    @Test
    void createsAndClearsNullableFieldsOnFullUpdate() throws Exception {
        var now = OffsetDateTime.parse("2026-12-15T08:00:00+08:00");
        var dto = new RoomDTO(42L, "A", "自习室", "江湾", null, null, RoomType.CLASSROOM,
                null, null, 30, ResourceStatus.NORMAL, null, now, now);
        when(service.create(eq(TOKEN), any())).thenReturn(dto);
        when(service.update(TOKEN, 42L, new UpdateRoomRequest(
                "A", "自习室", "江湾", null, null, RoomType.CLASSROOM, null, 30))).thenReturn(dto);
        mvc.perform(post(ROOMS).header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("NORMAL"));
        mvc.perform(put(ROOMS + "/42").header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content(FULL))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.departmentId").value(org.hamcrest.Matchers.nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"building", "floor", "departmentId"})
    void putRequiresEvenNullableFields(String field) throws Exception {
        String missing = FULL.replace(",\"" + field + "\":null", "");
        mvc.perform(put(ROOMS + "/42").header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content(missing))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsUnknownFieldsAndInvalidTypesAndRangesForBothMethods() throws Exception {
        for (String invalid : List.of(FULL.replace("}", ",\"status\":\"NORMAL\"}"),
                FULL.replace("\"floor\":null", "\"floor\":201"),
                FULL.replace("\"departmentId\":null", "\"departmentId\":0"),
                FULL.replace("30", "1.5"), FULL.replace("30", "\"30\""), FULL.replace("30", "0"),
                FULL.replace("\"A\"", "null"), FULL.replace("自习室", "  "),
                FULL.replace("江湾", "校".repeat(51)), FULL.replace("CLASSROOM", "UNKNOWN"))) {
            for (var method : List.of(post(ROOMS), put(ROOMS + "/42"))) {
                mvc.perform(method.header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON).content(invalid))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            }
        }
        verifyNoInteractions(service);
    }

    @Test
    void unavailableAuditReturnsExplicitDependencyFailure() throws Exception {
        when(service.create(eq(TOKEN), any())).thenThrow(
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AUDIT_UNAVAILABLE", "操作审计不可用"));
        mvc.perform(post(ROOMS).header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("AUDIT_UNAVAILABLE"));
    }
}
