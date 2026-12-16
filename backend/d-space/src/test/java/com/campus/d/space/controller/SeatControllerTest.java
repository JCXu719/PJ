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
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.SeatDTO;
import com.campus.d.space.dto.SeatDetailDTO;
import com.campus.d.space.dto.SeatInput;
import com.campus.d.space.dto.SeatListData;
import com.campus.d.space.mapper.SeatQuery;
import com.campus.d.space.service.SeatService;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class SeatControllerTest {

    private static final String LIST = "/api/v1/rooms/3/seats";
    private static final String ITEM = "/api/v1/seats/9";
    private static final String TOKEN = "Bearer test";
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-15T08:00:00+08:00");
    private static final SeatDTO SEAT = new SeatDTO(9L, 3L, "001", false, false,
            ResourceStatus.NORMAL, null, NOW, NOW);

    @Mock private SeatService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var mapper = Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
        mvc = MockMvcBuilders.standaloneSetup(new SeatController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();
    }

    @Test
    void filtersAndPage() throws Exception {
        var query = new SeatQuery(false, true, ResourceStatus.NORMAL, "001", 2, 5);
        when(service.list(TOKEN, ViewMode.ADMIN, 3L, query))
                .thenReturn(new PageResponse<>(List.of(), 2, 5, 1));
        mvc.perform(get(LIST).header("Authorization", TOKEN).param("hasFixedSocket", "false")
                        .param("hasTrackSocket", "true").param("seatNo", "001").param("viewMode", "ADMIN")
                        .param("status", "NORMAL").param("page", "2").param("size", "5"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(5));
    }

    @Test
    void includesParentSummaryAndOffset() throws Exception {
        when(service.get(TOKEN, ViewMode.PUBLIC, 9L)).thenReturn(new SeatDetailDTO(9L, 3L, "001", true, true,
                ResourceStatus.DISABLED, "检修", NOW, NOW, "R1", "一教", ResourceStatus.NORMAL, 5L));
        mvc.perform(get(ITEM).header("Authorization", TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.roomCode").value("R1")).andExpect(jsonPath("$.roomName").value("一教"))
                .andExpect(jsonPath("$.roomStatus").value("NORMAL")).andExpect(jsonPath("$.departmentId").value(5))
                .andExpect(jsonPath("$.status").value("DISABLED"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-15T08:00:00+08:00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?page=0", "?size=101", "?hasFixedSocket=1", "?status=BOOKED", "?viewMode=OTHER",
            "?seatNo=123456789012345678901234567890123"})
    void invalidFilters(String suffix) throws Exception {
        mvc.perform(get(LIST + suffix)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(service);
    }

    @Test
    void defaultsOnlyOnPostAndAcceptsExplicitFalseOnPut() throws Exception {
        var input = new SeatInput("001", false, false);
        when(service.create(TOKEN, 3L, input)).thenReturn(SEAT);
        when(service.update(TOKEN, 9L, input)).thenReturn(SEAT);
        mvc.perform(post(LIST).header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seatNo\":\"001\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.seatNo").value("001"))
                .andExpect(jsonPath("$.hasFixedSocket").value(false)).andExpect(jsonPath("$.hasTrackSocket").value(false));
        mvc.perform(put(ITEM).header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seatNo\":\"001\",\"hasFixedSocket\":false,\"hasTrackSocket\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.seatNo").value("001"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"seatNo\":\"1\",\"hasTrackSocket\":true}",
            "{\"seatNo\":\"1\",\"hasFixedSocket\":false}", "{\"hasFixedSocket\":true,\"hasTrackSocket\":true}"})
    void incompletePut(String body) throws Exception {
        mvc.perform(put(ITEM).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void invalidInputRejectedOnAllWritesBeforeDuplicateCheck() throws Exception {
        String full = "{\"seatNo\":\"001\",\"hasFixedSocket\":true,\"hasTrackSocket\":false}";
        for (String bad : List.of(full.replace("true", "1"), full.replace("true", "null"),
                full.replace("false", "\"false\""), full.replace("false", "null"),
                full.replace("\"001\"", "1"), full.replace("001", "  "), full.replace("001", "A".repeat(33)),
                full.replace("}", ",\"roomId\":3}"), full.replace("}", ",\"id\":4}"),
                full.replace("}", ",\"status\":\"NORMAL\"}"))) {
            mvc.perform(post(LIST).contentType(MediaType.APPLICATION_JSON).content(bad))
                    .andExpect(status().isBadRequest());
            mvc.perform(put(ITEM).contentType(MediaType.APPLICATION_JSON).content(bad))
                    .andExpect(status().isBadRequest());
            mvc.perform(post(LIST + "/batch").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"seats\":[" + full + "," + full + "," + bad + "]}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        verifyNoInteractions(service);
    }

    private String batch(int count) {
        return IntStream.range(0, count).mapToObj(i -> "{\"seatNo\":\"" + i + "\"}")
                .collect(Collectors.joining(",", "{\"seats\":[", "]}"));
    }

    @Test
    void batchSizeAndWrapper() throws Exception {
        for (String bad : List.of("[]", "{\"seats\":[null]}", batch(0), batch(201),
                batch(1).replace("]}", "],\"roomId\":3}"))) {
            mvc.perform(post(LIST + "/batch").contentType(MediaType.APPLICATION_JSON).content(bad))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
        when(service.batch(eq(TOKEN), eq(3L), any())).thenAnswer(invocation -> {
            List<SeatInput> values = invocation.getArgument(2);
            return new SeatListData(values.stream().map(item -> new SeatDTO(Long.parseLong(item.seatNo()) + 1,
                    3L, item.seatNo(), false, false, ResourceStatus.NORMAL, null, NOW, NOW)).toList());
        });
        for (int size : List.of(1, 200)) {
            mvc.perform(post(LIST + "/batch").header("Authorization", TOKEN)
                            .contentType(MediaType.APPLICATION_JSON).content(batch(size)))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.items.length()").value(size))
                    .andExpect(jsonPath("$.page").doesNotExist());
        }
    }

    @Test
    void mapsDuplicateToConflict() throws Exception {
        when(service.batch(eq(TOKEN), eq(3L), any())).thenThrow(ApiException.conflict("SEAT_NO_DUPLICATE", "重复"));
        mvc.perform(post(LIST + "/batch").header("Authorization", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(batch(1)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SEAT_NO_DUPLICATE"));
    }
}
