package com.campus.d.space.controller;

import static com.campus.d.space.domain.ResourceStatus.DISABLED;
import static com.campus.d.space.domain.ResourceStatus.NORMAL;
import static com.campus.d.space.domain.ResourceStatus.RETIRED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campus.common.exception.GlobalExceptionHandler;
import com.campus.d.space.client.RbacClient;
import com.campus.d.space.client.RbacClient.Role;
import com.campus.d.space.client.RbacClient.Viewer;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.Seat;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.RoomOpeningTimeMapper;
import com.campus.d.space.mapper.SeatMapper;
import com.campus.d.space.service.RoomService;
import com.campus.d.space.service.SeatService;
import com.campus.d.space.service.SpaceAuditPort;
import com.campus.d.space.service.SpaceReservationPort;
import com.campus.d.space.service.SpaceReservationPort.Decision;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class ResourceStatusControllerTest {

    private static final String ROOM = "/api/v1/rooms/3/status";
    private static final String SEAT = "/api/v1/seats/9/status";
    private static final String TOKEN = "Bearer test";
    private static final Role GLOBAL = new Role("SUPER_ADMIN", "GLOBAL", null);
    private static final Role MANAGER = new Role("CLASSROOM_ADMIN", "ROOM", 3L);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 15, 9, 0);

    @Mock private RbacClient rbac;
    @Mock private RoomMapper rooms;
    @Mock private SeatMapper seats;
    @Mock private RoomOpeningTimeMapper times;
    @Mock private SpaceReservationPort reservations;
    @Mock private SpaceAuditPort audit;
    @Mock private DataSource source;
    @Mock private Connection connection;

    private MockMvc mvc(SpaceReservationPort m1, SpaceAuditPort log) {
        var tx = new DataSourceTransactionManager(source);
        var room = new RoomService(rbac, rooms, seats, times, tx, Optional.ofNullable(log), Optional.ofNullable(m1));
        var seat = new SeatService(rbac, rooms, seats, tx, Optional.ofNullable(log), Optional.ofNullable(m1));
        var mapper = Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
        return MockMvcBuilders.standaloneSetup(new RoomController(room), new SeatController(seat))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();
    }

    private ResultActions change(MockMvc mvc, String path, String body) throws Exception {
        return mvc.perform(patch(path).header("Authorization", TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions change(String path, ResourceStatus target) throws Exception {
        return change(mvc(reservations, audit), path, "{\"status\":\"" + target + "\",\"reason\":\"新原因\"}");
    }

    private Room room(ResourceStatus status, String reason) {
        Room room = new Room();
        room.setId(3L);
        room.setDepartmentId(4L);
        room.setStatus(status);
        room.setStatusReason(reason);
        room.setCreatedAt(NOW);
        room.setUpdatedAt(NOW);
        return room;
    }

    private Seat seat(ResourceStatus status, String reason) {
        Seat seat = new Seat();
        seat.setId(9L);
        seat.setRoomId(3L);
        seat.setSeatNo("001");
        seat.setHasFixedSocket(false);
        seat.setHasTrackSocket(true);
        seat.setStatus(status);
        seat.setStatusReason(reason);
        seat.setCreatedAt(NOW);
        seat.setUpdatedAt(NOW);
        return seat;
    }

    private void login(Role role) {
        when(rbac.me(TOKEN)).thenReturn(new Viewer(1L, 4L, List.of(role)));
    }

    private void locked(String path, Role role, ResourceStatus before) throws SQLException {
        login(role);
        when(source.getConnection()).thenReturn(connection);
        String reason = before == NORMAL ? null : "原原因";
        if (ROOM.equals(path)) {
            when(rbac.departments()).thenReturn(Map.of(4L, "计算机学院"));
            when(rooms.findByIdForUpdate(3L)).thenReturn(room(before, reason));
        } else {
            // 定位结果可能已过期，状态只能取锁定后的记录。
            when(seats.findById(9L)).thenReturn(seat(NORMAL, null));
            when(rooms.findByIdForUpdate(3L)).thenReturn(room(DISABLED, "整室停用"));
            when(seats.findByIdForUpdate(9L)).thenReturn(seat(before, reason));
        }
    }

    private void noUpdate() {
        verify(rooms, never()).updateStatus(any(), any(), any(), any());
        verify(seats, never()).updateStatus(any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"NORMAL, DISABLED", "DISABLED, NORMAL", "NORMAL, RETIRED", "DISABLED, RETIRED"})
    void roomTransitionsOnlyChangeRoom(ResourceStatus before, ResourceStatus target) throws Exception {
        locked(ROOM, target == RETIRED ? GLOBAL : MANAGER, before);
        String reason = target == NORMAL ? null : "新原因";
        when(reservations.coordinate(3L, null, before, target)).thenReturn(Decision.READY);
        when(rooms.updateStatus(3L, before, target, reason)).thenReturn(1);
        when(rooms.findById(3L)).thenReturn(room(target, reason));
        when(audit.append(any())).thenReturn(1L);

        change(ROOM, target).andExpect(status().isOk()).andExpect(jsonPath("$.status").value(target.name()))
                .andExpect(jsonPath("$.departmentName").value("计算机学院"))
                .andExpect(jsonPath("$.statusReason").value(reason));

        var event = ArgumentCaptor.forClass(SpaceAuditPort.Event.class);
        var order = inOrder(rooms, reservations, audit, connection);
        order.verify(rooms).findByIdForUpdate(3L);
        order.verify(reservations).coordinate(3L, null, before, target);
        order.verify(rooms).updateStatus(3L, before, target, reason);
        order.verify(audit).append(event.capture());
        order.verify(connection).commit();
        assertThat(event.getValue().beforeStatus()).isEqualTo(before.name());
        assertThat(event.getValue().afterStatus()).isEqualTo(target.name());
        assertThat(event.getValue().detail()).isEqualTo("新原因");
        verifyNoInteractions(seats, times);
    }

    @ParameterizedTest
    @CsvSource({"NORMAL, DISABLED", "DISABLED, NORMAL", "NORMAL, RETIRED", "DISABLED, RETIRED"})
    void seatTransitionsLockParentFirstAndPreserveRoom(ResourceStatus before, ResourceStatus target) throws Exception {
        locked(SEAT, target == RETIRED ? new Role("OPERATION_ADMIN", "GLOBAL", null) : MANAGER, before);
        String reason = target == NORMAL ? null : "新原因";
        when(reservations.coordinate(3L, 9L, before, target)).thenReturn(Decision.READY);
        when(seats.updateStatus(9L, 3L, before, target, reason)).thenReturn(1);
        when(seats.findById(9L)).thenReturn(seat(NORMAL, null), seat(target, reason));
        when(audit.append(any())).thenReturn(1L);

        change(SEAT, target).andExpect(status().isOk()).andExpect(jsonPath("$.status").value(target.name()))
                .andExpect(jsonPath("$.seatNo").value("001")).andExpect(jsonPath("$.statusReason").value(reason));

        var order = inOrder(rooms, seats, reservations, audit, connection);
        order.verify(rooms).findByIdForUpdate(3L);
        order.verify(seats).findByIdForUpdate(9L);
        order.verify(reservations).coordinate(3L, 9L, before, target);
        order.verify(seats).updateStatus(9L, 3L, before, target, reason);
        order.verify(audit).append(any());
        order.verify(connection).commit();
        verify(rooms, never()).updateStatus(any(), any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"true, NORMAL", "true, DISABLED", "true, RETIRED",
            "false, NORMAL", "false, DISABLED", "false, RETIRED"})
    void sameStatusDoesNotRewriteOrCallDependencies(boolean isRoom, ResourceStatus state) throws Exception {
        String path = isRoom ? ROOM : SEAT;
        locked(path, GLOBAL, state);
        change(path, state).andExpect(status().isOk()).andExpect(jsonPath("$.status").value(state.name()))
                .andExpect(jsonPath("$.statusReason").value(state == NORMAL ? null : "原原因"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-15T09:00:00+08:00"));
        noUpdate();
        verifyNoInteractions(reservations, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void invalidRequestsRejectedBeforeLookup(String path) throws Exception {
        var mvc = mvc(null, null);
        for (String body : List.of("{}", "{\"status\":0}", "{\"status\":\"normal\"}",
                "{\"status\":\"DISABLED\"}", "{\"status\":\"RETIRED\",\"reason\":\"\u00a0\"}", "{\"status\":\"RETIRED\",\"reason\":null}",
                "{\"status\":\"DISABLED\",\"reason\":\" 　\"}", "{\"status\":\"NORMAL\",\"reason\":5}",
                "{\"status\":\"NORMAL\",\"id\":1}", "{\"status\":\"NORMAL\",\"reason\":\"" + "字".repeat(256) + "\"}")) {
            change(mvc, path, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        change(mvc, path.replaceAll("/[39]/", "/0/"), "{\"status\":\"NORMAL\"}")
                .andExpect(status().isBadRequest());
        verifyNoInteractions(rbac, rooms, seats, source);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"status\":\"NORMAL\"}", "{\"status\":\"NORMAL\",\"reason\":null}"})
    void restoreAllowsAbsentOrNullReason(String body) throws Exception {
        locked(ROOM, MANAGER, DISABLED);
        when(reservations.coordinate(3L, null, DISABLED, NORMAL)).thenReturn(Decision.READY);
        when(rooms.updateStatus(3L, DISABLED, NORMAL, null)).thenReturn(1);
        when(rooms.findById(3L)).thenReturn(room(NORMAL, null));
        when(audit.append(any())).thenReturn(1L);
        change(mvc(reservations, audit), ROOM, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NORMAL")).andExpect(jsonPath("$.statusReason").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void classroomAdminCannotEvenRepeatRetirement(String path) throws Exception {
        login(MANAGER);
        change(path, RETIRED).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"));
        verifyNoInteractions(rooms, seats, reservations, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void otherRoomGrantCannotDisable(String path) throws Exception {
        login(new Role("CLASSROOM_ADMIN", "ROOM", 8L));
        if (SEAT.equals(path)) {
            when(seats.findById(9L)).thenReturn(seat(NORMAL, null));
            when(source.getConnection()).thenReturn(connection);
            when(rooms.findByIdForUpdate(3L)).thenReturn(room(NORMAL, null));
        }
        change(path, DISABLED).andExpect(status().isForbidden());
        noUpdate();
        verifyNoInteractions(reservations, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void retiredCannotReturnToNormalOrDisabled(String path) throws Exception {
        locked(path, GLOBAL, RETIRED);
        for (ResourceStatus target : List.of(NORMAL, DISABLED)) {
            change(path, target).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ROOM.equals(path) ? "ROOM_RETIRED" : "SEAT_RETIRED"));
        }
        noUpdate();
        verifyNoInteractions(reservations, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void activeReservationsBlockRetirement(String path) throws Exception {
        locked(path, GLOBAL, DISABLED);
        when(reservations.coordinate(3L, ROOM.equals(path) ? null : 9L, DISABLED, RETIRED))
                .thenReturn(Decision.ACTIVE_RESERVATIONS);
        change(path, RETIRED).andExpect(status().isConflict()).andExpect(jsonPath("$.code")
                .value(ROOM.equals(path) ? "ROOM_HAS_ACTIVE_RESERVATIONS" : "SEAT_HAS_ACTIVE_RESERVATIONS"));
        verify(connection).rollback();
        noUpdate();
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void missingDependenciesPreventWrites(String path) throws Exception {
        locked(path, GLOBAL, NORMAL);
        String body = "{\"status\":\"DISABLED\",\"reason\":\"" + "字".repeat(255) + "\"}";
        change(mvc(null, audit), path, body).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("M1_UNAVAILABLE"));
        change(mvc(reservations, null), path, body).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUDIT_UNAVAILABLE"));
        noUpdate();
        verifyNoInteractions(reservations, audit);
    }

    @Test
    void failedOrUnknownReservationDecisionBlocksRestore() throws Exception {
        locked(SEAT, MANAGER, DISABLED);
        when(reservations.coordinate(3L, 9L, DISABLED, NORMAL))
                .thenThrow(new IllegalStateException()).thenReturn(null);
        for (int i = 0; i < 2; i++) {
            change(SEAT, NORMAL).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("M1_UNAVAILABLE"));
        }
        noUpdate();
        verifyNoInteractions(audit);
    }

    @Test
    void seatParentMismatchAfterLockPreventsWrite() throws Exception {
        locked(SEAT, MANAGER, NORMAL);
        Seat moved = seat(NORMAL, null);
        moved.setRoomId(8L);
        when(seats.findByIdForUpdate(9L)).thenReturn(moved);
        change(SEAT, DISABLED).andExpect(status().isForbidden());
        noUpdate();
        verifyNoInteractions(reservations, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void auditFailureAfterUpdateRollsBackLocalTransaction(String path) throws Exception {
        locked(path, GLOBAL, NORMAL);
        when(reservations.coordinate(3L, ROOM.equals(path) ? null : 9L, NORMAL, DISABLED))
                .thenReturn(Decision.READY);
        if (ROOM.equals(path)) {
            when(rooms.updateStatus(3L, NORMAL, DISABLED, "新原因")).thenReturn(1);
            when(rooms.findById(3L)).thenReturn(room(DISABLED, "新原因"));
        } else {
            when(seats.updateStatus(9L, 3L, NORMAL, DISABLED, "新原因")).thenReturn(1);
            when(seats.findById(9L)).thenReturn(seat(NORMAL, null), seat(DISABLED, "新原因"));
        }
        when(audit.append(any())).thenThrow(new IllegalStateException());
        change(path, DISABLED).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUDIT_UNAVAILABLE"));
        var order = inOrder(rooms, seats, audit, connection);
        if (ROOM.equals(path)) {
            order.verify(rooms).updateStatus(3L, NORMAL, DISABLED, "新原因");
        } else {
            order.verify(seats).updateStatus(9L, 3L, NORMAL, DISABLED, "新原因");
        }
        order.verify(audit).append(any());
        order.verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void missingResourceHasSpecificError(String path) throws Exception {
        login(GLOBAL);
        if (ROOM.equals(path)) {
            when(rbac.departments()).thenReturn(Map.of());
            when(source.getConnection()).thenReturn(connection);
        }
        change(path, DISABLED).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ROOM.equals(path) ? "ROOM_NOT_FOUND" : "SEAT_NOT_FOUND"));
        noUpdate();
        verifyNoInteractions(reservations, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void conditionalUpdateMissRollsBackWithoutSuccessAudit(String path) throws Exception {
        locked(path, GLOBAL, NORMAL);
        when(reservations.coordinate(3L, ROOM.equals(path) ? null : 9L, NORMAL, DISABLED))
                .thenReturn(Decision.READY);
        change(path, DISABLED).andExpect(status().isConflict()).andExpect(jsonPath("$.code")
                .value(ROOM.equals(path) ? "ROOM_STATUS_CONFLICT" : "SEAT_STATUS_CONFLICT"));
        verify(connection).rollback();
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOM, SEAT})
    void studentCannotChangeStatus(String path) throws Exception {
        login(new Role("STUDENT", "GLOBAL", null));
        change(path, NORMAL).andExpect(status().isForbidden());
        verifyNoInteractions(rooms, seats, reservations, audit);
    }
}
