package com.campus.d.space.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campus.common.exception.GlobalExceptionHandler;
import com.campus.d.space.client.RbacClient;
import com.campus.d.space.client.RbacClient.Role;
import com.campus.d.space.client.RbacClient.Viewer;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.RoomOpeningTime;
import com.campus.d.space.dto.OpeningTimeSlotInput;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.RoomOpeningTimeMapper;
import com.campus.d.space.service.OpeningTimeService;
import com.campus.d.space.service.SpaceAuditPort;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class OpeningTimeControllerTest {

    private static final String PATH = "/api/v1/rooms/3/opening-times";
    private static final String TOKEN = "Bearer test";
    private static final String SLOT = "{\"weekday\":1,\"openTime\":\"08:00:00\",\"closeTime\":\"12:00:00\"}";
    private static final Role ADMIN = new Role("SUPER_ADMIN", "GLOBAL", null);
    private static final Role STUDENT = new Role("STUDENT", "GLOBAL", null);

    @Mock private RbacClient rbac;
    @Mock private RoomMapper rooms;
    @Mock private RoomOpeningTimeMapper times;
    @Mock private SpaceAuditPort audit;
    @Mock private DataSource source;
    @Mock private Connection connection;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = controller(Optional.of(audit));
    }

    private MockMvc controller(Optional<SpaceAuditPort> port) {
        var service = new OpeningTimeService(rbac, rooms, times, new DataSourceTransactionManager(source), port);
        var mapper = Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
        return MockMvcBuilders.standaloneSetup(new OpeningTimeController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();
    }

    private void login(Role role) {
        when(rbac.me(TOKEN)).thenReturn(new Viewer(7L, 2L, List.of(role)));
    }

    private Room transaction() throws SQLException {
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        Room room = new Room();
        room.setId(3L);
        room.setDepartmentId(2L);
        room.setStatus(ResourceStatus.NORMAL);
        return room;
    }

    private RoomOpeningTime row(boolean enabled) {
        var slot = new RoomOpeningTime();
        slot.setId(9L);
        slot.setRoomId(3L);
        slot.setWeekday(1);
        slot.setOpenTime(LocalTime.of(8, 0));
        slot.setCloseTime(LocalTime.NOON);
        slot.setIsEnabled(enabled);
        slot.setCreatedAt(LocalDateTime.of(2026, 12, 15, 8, 0));
        slot.setUpdatedAt(slot.getCreatedAt());
        return slot;
    }

    private ResultActions replace(String body) throws Exception {
        return mvc.perform(put(PATH).header("Authorization", TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String slots(String... items) {
        return "{\"slots\":[" + String.join(",", items) + "]}";
    }

    @Test
    void publicAndAdminFilterPreciselyAndSerializeTimes() throws Exception {
        login(STUDENT);
        Room room = transaction();
        when(rooms.findById(3L)).thenReturn(room);
        when(times.search(3L, null, null)).thenReturn(List.of(row(false)));
        mvc.perform(get(PATH).header("Authorization", TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].roomId").value(3))
                .andExpect(jsonPath("$.items[0].openTime").value("08:00:00"))
                .andExpect(jsonPath("$.items[0].closeTime").value("12:00:00"))
                .andExpect(jsonPath("$.items[0].isEnabled").value(false))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-15T08:00:00+08:00"))
                .andExpect(jsonPath("$.total").doesNotExist());
        login(ADMIN);
        for (boolean enabled : List.of(true, false)) {
            mvc.perform(get(PATH).header("Authorization", TOKEN).param("weekday", "7")
                            .param("viewMode", "ADMIN").param("isEnabled", Boolean.toString(enabled)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
            verify(times).search(3L, 7, enabled);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"?weekday=0", "?weekday=8", "?weekday=1.5", "?isEnabled=1", "?viewMode=BAD"})
    void rejectsInvalidQuery(String suffix) throws Exception {
        mvc.perform(get(PATH + suffix).header("Authorization", TOKEN))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(rbac, source);
    }

    @Test
    void rejectsBadEnvelopeFieldsTypesAndTimeFormatsBeforeWriting() throws Exception {
        for (String invalid : List.of("{}", "[]", "{\"slots\":null}", "{\"slots\":[],\"id\":1}",
                "{\"slots\":{}}", slots("null"), slots("{}"), slots(SLOT.replace(":1,", ":0,")),
                slots(SLOT.replace(":1,", ":8,")), slots(SLOT.replace(":1,", ":1.5,")),
                slots(SLOT.replace(":1,", ":\"1\",")), slots(SLOT.replace("}", ",\"id\":5}")),
                slots(SLOT.replace("}", ",\"isEnabled\":null}")), slots(SLOT.replace("}", ",\"isEnabled\":\"false\"}")),
                slots(SLOT.replace("}", ",\"isEnabled\":1}")), slots(SLOT.replace("\"08:00:00\"", "80000")),
                slots(SLOT.replace("08:00:00", "08:00")), slots(SLOT.replace("08:00:00", "8:00:00")),
                slots(SLOT.replace("08:00:00", "24:00:00")), slots(SLOT.replace("08:00:00", "08:60:00")),
                slots(SLOT.replace("08:00:00", "08:00:60")), slots(SLOT.replace("08:00:00", "08:00:00.1")))) {
            replace(invalid).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        verifyNoInteractions(rbac, source, times);
    }

    @ParameterizedTest
    @ValueSource(strings = {"08:00:00", "07:59:59", "00:00:00"})
    void invalidRangeKeepsOriginalIndexAndSeconds(String close) throws Exception {
        login(ADMIN);
        replace(slots(SLOT.replace(":1,", ":7,"), SLOT.replace("12:00:00", close)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OPENING_TIME_INVALID_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("slots[1].closeTime"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value(close + " 必须晚于 08:00:00"));
        verifyNoInteractions(source, times, audit);
    }

    @Test
    void rejectsDuplicatesRegardlessOfEnabledFlag() throws Exception {
        login(ADMIN);
        String disabled = SLOT.replace("}", ",\"isEnabled\":false}");
        for (String body : List.of(slots(SLOT, SLOT), slots(SLOT, disabled), slots(disabled, disabled))) {
            replace(body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OPENING_TIME_DUPLICATE"));
        }
        verifyNoInteractions(source, times, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"09:00:00/10:00:00", "11:59:59/14:00:00", "08:00:00/13:00:00", "07:00:00/09:00:00"})
    void rejectsContainmentAndPartialOverlapInUnsortedInput(String range) throws Exception {
        login(ADMIN);
        String[] parts = range.split("/");
        String other = SLOT.replace("08:00:00", parts[0]).replace("12:00:00", parts[1]);
        replace(slots(other, SLOT.replace(":1,", ":2,"), SLOT))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OPENING_TIME_OVERLAP"));
        verifyNoInteractions(source, times, audit);
    }

    @Test
    void acceptsAdjacentDisabledOverlapsAndDifferentDays() throws Exception {
        login(new Role("CLASSROOM_ADMIN", "ROOM", 3L));
        Room room = transaction();
        when(rooms.findByIdForUpdate(3L)).thenReturn(room);
        String next = SLOT.replace("12:00:00", "23:59:59").replace("08:00:00", "12:00:00");
        String disabled = SLOT.replace("08:00:00", "00:00:00").replace("}", ",\"isEnabled\":false}");
        var expected = List.of(
                new OpeningTimeSlotInput(1, LocalTime.NOON, LocalTime.of(23, 59, 59), true),
                new OpeningTimeSlotInput(1, LocalTime.MIDNIGHT, LocalTime.NOON, false),
                new OpeningTimeSlotInput(7, LocalTime.of(8, 0), LocalTime.NOON, true),
                new OpeningTimeSlotInput(1, LocalTime.of(8, 0), LocalTime.NOON, true));
        when(times.deleteByRoomId(3L)).thenReturn(2);
        when(times.insertSlots(3L, expected)).thenReturn(4);
        var saved = expected.stream().sorted(java.util.Comparator.comparingInt(OpeningTimeSlotInput::weekday)
                .thenComparing(OpeningTimeSlotInput::openTime)).map(input -> {
                    var slot = row(input.isEnabled());
                    slot.setWeekday(input.weekday());
                    slot.setOpenTime(input.openTime());
                    slot.setCloseTime(input.closeTime());
                    return slot;
                }).toList();
        when(times.findByRoomId(3L)).thenReturn(saved);
        when(audit.append(any())).thenReturn(12L);
        replace(slots(next, disabled, SLOT.replace(":1,", ":7,"), SLOT)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].openTime").value("00:00:00"))
                .andExpect(jsonPath("$.items[0].isEnabled").value(false))
                .andExpect(jsonPath("$.items[3].weekday").value(7));
        var order = inOrder(rooms, times, audit, connection);
        order.verify(rooms).findByIdForUpdate(3L);
        order.verify(times).deleteByRoomId(3L);
        order.verify(times).insertSlots(3L, expected);
        order.verify(times).findByRoomId(3L);
        order.verify(audit).append(any());
        order.verify(connection).commit();
        assertAudit(2, 4);
    }

    private void assertAudit(int before, int after) {
        verify(audit).append(org.mockito.ArgumentMatchers.argThat(event ->
                event.roomId() == 3L && event.operatorId() == 7L
                        && event.detail().equals("整周开放时段替换：原 " + before + " 条，新 " + after + " 条")));
    }

    @Test
    void clearUsesSameTransactionAndOneAudit() throws Exception {
        login(ADMIN);
        Room room = transaction();
        when(rooms.findByIdForUpdate(3L)).thenReturn(room);
        when(times.deleteByRoomId(3L)).thenReturn(3);
        when(audit.append(any())).thenReturn(11L);
        replace(slots()).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        verify(times, never()).insertSlots(any(), any());
        assertAudit(3, 0);
        verify(connection).commit();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void unavailableAuditPreventsDeletion(boolean clear) throws Exception {
        mvc = controller(Optional.empty());
        login(ADMIN);
        Room room = transaction();
        when(rooms.findByIdForUpdate(3L)).thenReturn(room);
        replace(clear ? slots() : slots(SLOT)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUDIT_UNAVAILABLE"));
        verifyNoInteractions(times);
        verify(connection, never()).commit();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rollsBackAfterAuditFailure(boolean clear) throws Exception {
        login(ADMIN);
        Room room = transaction();
        when(rooms.findByIdForUpdate(3L)).thenReturn(room);
        when(times.deleteByRoomId(3L)).thenReturn(3);
        if (!clear) {
            when(times.insertSlots(eq(3L), any())).thenReturn(1);
            when(times.findByRoomId(3L)).thenReturn(List.of(row(true)));
        }
        when(audit.append(any())).thenThrow(new IllegalStateException());
        replace(clear ? slots() : slots(SLOT)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUDIT_UNAVAILABLE"));
        var order = inOrder(times, audit, connection);
        order.verify(times).deleteByRoomId(3L);
        order.verify(audit).append(any());
        order.verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @Test
    void laterChunkConflictRollsBackDeletionAndFirstChunk() throws Exception {
        login(ADMIN);
        Room room = transaction();
        when(rooms.findByIdForUpdate(3L)).thenReturn(room);
        when(times.deleteByRoomId(3L)).thenReturn(3);
        when(times.insertSlots(eq(3L), any())).thenReturn(500).thenThrow(new DuplicateKeyException("duplicate"));
        var format = DateTimeFormatter.ofPattern("HH:mm:ss");
        String[] adjacent = IntStream.range(0, 501).mapToObj(i -> SLOT
                .replace("08:00:00", format.format(LocalTime.ofSecondOfDay(i)))
                .replace("12:00:00", format.format(LocalTime.ofSecondOfDay(i + 1)))).toArray(String[]::new);
        replace(slots(adjacent)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPENING_TIME_DUPLICATE"));
        verify(times).deleteByRoomId(3L);
        verify(times, org.mockito.Mockito.times(2)).insertSlots(eq(3L), any());
        verify(connection).rollback();
        verify(connection, never()).commit();
        verifyNoInteractions(audit);
    }

    @Test
    void rejectsUnauthorizedViewsAndWrites() throws Exception {
        login(STUDENT);
        mvc.perform(get(PATH).header("Authorization", TOKEN).param("viewMode", "ADMIN"))
                .andExpect(status().isForbidden());
        replace(slots()).andExpect(status().isForbidden());
        verifyNoInteractions(source);
        Room other = transaction();
        other.setDepartmentId(9L);
        when(rooms.findById(3L)).thenReturn(other);
        mvc.perform(get(PATH).header("Authorization", TOKEN)).andExpect(status().isForbidden());
        login(new Role("CLASSROOM_ADMIN", "ROOM", 4L));
        when(rooms.findByIdForUpdate(3L)).thenReturn(other);
        replace(slots()).andExpect(status().isForbidden());
        verifyNoInteractions(times, audit);
    }

    @Test
    void rejectsMissingAndRetiredRoomBeforeDeleting() throws Exception {
        login(ADMIN);
        Room room = transaction();
        room.setStatus(ResourceStatus.RETIRED);
        when(rooms.findByIdForUpdate(3L)).thenReturn(null, room);
        replace(slots()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
        replace(slots(SLOT)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_RETIRED"));
        verifyNoInteractions(times, audit);
    }
}
