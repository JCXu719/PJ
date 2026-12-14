package com.campus.d.space.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.campus.common.exception.ApiException;
import com.campus.d.space.client.RbacClient;
import com.campus.d.space.client.RbacClient.Role;
import com.campus.d.space.client.RbacClient.Viewer;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.RoomType;
import com.campus.d.space.dto.CreateRoomRequest;
import com.campus.d.space.dto.UpdateRoomRequest;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.RoomOpeningTimeMapper;
import com.campus.d.space.mapper.SeatMapper;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

@ExtendWith(MockitoExtension.class)
class RoomWriteServiceTest {

    private static final String TOKEN = "Bearer test";
    private static final Role ADMIN = new Role("SUPER_ADMIN", "GLOBAL", null);
    private static final Role MANAGER = new Role("CLASSROOM_ADMIN", "ROOM", 42L);
    private static final CreateRoomRequest CREATE = new CreateRoomRequest(
            "A", "新名称", "江湾", null, null, RoomType.CLASSROOM, null, 30);
    private static final UpdateRoomRequest UPDATE = new UpdateRoomRequest(
            "A", "新名称", "江湾", null, null, RoomType.CLASSROOM, null, 30);

    @Mock private DataSource source;
    @Mock private Connection connection;
    @Mock private RoomMapper rooms;
    @Mock private SeatMapper seats;
    @Mock private RoomOpeningTimeMapper times;
    @Mock private SpaceAuditPort audit;
    @Mock private RbacClient rbac;
    private RoomService service;

    @BeforeEach
    void setUp() {
        service = service(Optional.of(audit));
    }

    private RoomService service(Optional<SpaceAuditPort> port) {
        return new RoomService(rbac, rooms, seats, times, new DataSourceTransactionManager(source), port, Optional.empty());
    }

    private void login(Role... roles) {
        when(rbac.me(TOKEN)).thenReturn(new Viewer(7L, 1L, List.of(roles)));
    }

    private void enableTransaction() throws SQLException {
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
    }

    private Room room(ResourceStatus status, String name) {
        Room room = new Room();
        room.setId(42L);
        room.setRoomCode("A");
        room.setRoomName(name);
        room.setCampus("江湾");
        room.setRoomType(RoomType.CLASSROOM);
        room.setCapacity(30);
        room.setStatus(status);
        room.setStatusReason(status == ResourceStatus.NORMAL ? null : "检修");
        room.setCreatedAt(LocalDateTime.of(2026, 12, 15, 9, 0));
        room.setUpdatedAt(room.getCreatedAt());
        return room;
    }

    private void insertedRoom() {
        when(rooms.insert(any())).thenAnswer(call -> {
            call.getArgument(0, Room.class).setId(42L);
            return 1;
        });
        when(rooms.findById(42L)).thenReturn(room(ResourceStatus.NORMAL, "新名称"));
    }

    @Test
    void globalOperatorCreatesWithGeneratedIdAndRequiresReceiptBeforeCommit() throws SQLException {
        login(new Role("OPERATION_ADMIN", "GLOBAL", null));
        enableTransaction();
        insertedRoom();
        when(audit.append(any())).thenReturn(12L);
        var result = service.create(TOKEN, CREATE);
        assertThat(result.id()).isEqualTo(42L);
        assertThat(result.status()).isEqualTo(ResourceStatus.NORMAL);
        var order = inOrder(rooms, audit, connection);
        order.verify(rooms).codeExists("A", null);
        order.verify(rooms).insert(any());
        var event = ArgumentCaptor.forClass(SpaceAuditPort.Event.class);
        order.verify(audit).append(event.capture());
        order.verify(connection).commit();
        assertThat(event.getValue().operatorId()).isEqualTo(7L);
        assertThat(event.getValue().businessId()).isEqualTo("42");
        assertThat(event.getValue().requestKey()).isNotBlank();
        assertThat(event.getValue().afterStatus()).isEqualTo("NORMAL");
    }

    @Test
    void classroomManagerRenamesOnlyWhilePreservingDisabledStatus() throws SQLException {
        login(MANAGER);
        enableTransaction();
        when(rooms.findByIdForUpdate(42L)).thenReturn(room(ResourceStatus.DISABLED, "旧名称"));
        when(rooms.update(any())).thenReturn(1);
        when(rooms.findById(42L)).thenReturn(room(ResourceStatus.DISABLED, "新名称"));
        when(audit.append(any())).thenReturn(1L);
        var result = service.update(TOKEN, 42L, UPDATE);
        assertThat(result.roomName()).isEqualTo("新名称");
        assertThat(result.status()).isEqualTo(ResourceStatus.DISABLED);
        assertThat(result.statusReason()).isEqualTo("检修");
        var order = inOrder(rooms, audit, connection);
        order.verify(rooms).findByIdForUpdate(42L);
        order.verify(rooms).codeExists("A", 42L);
        order.verify(rooms).update(any());
        order.verify(audit).append(any());
        order.verify(connection).commit();
    }

    @Test
    void globalAdminCanClearDepartmentBuildingAndFloor() throws SQLException {
        login(ADMIN);
        enableTransaction();
        Room before = room(ResourceStatus.NORMAL, "旧名称");
        before.setBuilding("一教");
        before.setFloor(3);
        before.setDepartmentId(1L);
        when(rooms.findByIdForUpdate(42L)).thenReturn(before);
        when(rooms.update(any())).thenReturn(1);
        when(rooms.findById(42L)).thenReturn(room(ResourceStatus.NORMAL, "新名称"));
        when(audit.append(any())).thenReturn(1L);
        service.update(TOKEN, 42L, UPDATE);
        var updated = ArgumentCaptor.forClass(Room.class);
        verify(rooms).update(updated.capture());
        assertThat(updated.getValue().getId()).isEqualTo(42L);
        assertThat(updated.getValue().getBuilding()).isNull();
        assertThat(updated.getValue().getFloor()).isNull();
        assertThat(updated.getValue().getDepartmentId()).isNull();
    }

    @Test
    void cannotCombineRolesOrUseWrongRoomGrant() {
        login(new Role("SUPER_ADMIN", "ROOM", 42L), new Role("OPERATION_ADMIN", "DEPARTMENT", 3L),
                new Role("STUDENT", "GLOBAL", null), new Role("CLASSROOM_ADMIN", "ROOM", 1L));
        assertError(() -> service.create(TOKEN, CREATE), "AUTH_FORBIDDEN");
        assertError(() -> service.update(TOKEN, 42L, UPDATE), "AUTH_FORBIDDEN");
        verifyNoInteractions(source, rooms, audit);
    }

    @Test
    void cannotChangeRestrictedFieldsEvenWhenClearing() throws SQLException {
        login(MANAGER);
        enableTransaction();
        Room current = room(ResourceStatus.NORMAL, "旧名称");
        current.setDepartmentId(3L);
        when(rooms.findByIdForUpdate(42L)).thenReturn(current);
        assertError(() -> service.update(TOKEN, 42L, UPDATE), "AUTH_FORBIDDEN");
        verify(rooms, never()).update(any());
        verifyNoInteractions(audit);
    }

    @Test
    void unknownDepartmentRejectedBeforeTransaction() {
        login(ADMIN);
        when(rbac.departments()).thenReturn(Map.of(1L, "计算机学院"));
        var request = new CreateRoomRequest("A", "名", "校", null, null, RoomType.CLASSROOM, 9L, 3);
        assertError(() -> service.create(TOKEN, request), "VALIDATION_ERROR");
        verifyNoInteractions(source, rooms, audit);
    }

    @Test
    void missingOrAlreadyRetiredLockedRowIsNeverUpdated() throws SQLException {
        login(ADMIN);
        enableTransaction();
        when(rooms.findByIdForUpdate(42L)).thenReturn(null, room(ResourceStatus.RETIRED, "旧名称"));
        assertError(() -> service.update(TOKEN, 42L, UPDATE), "ROOM_NOT_FOUND");
        assertError(() -> service.update(TOKEN, 42L, UPDATE), "ROOM_RETIRED");
        verify(rooms, never()).update(any());
        verifyNoInteractions(audit);
    }

    @Test
    void guardedUpdateLosingStatusRaceRollsBack() throws SQLException {
        login(ADMIN);
        enableTransaction();
        when(rooms.findByIdForUpdate(42L)).thenReturn(room(ResourceStatus.NORMAL, "旧名称"));
        when(rooms.update(any())).thenReturn(0);
        assertError(() -> service.update(TOKEN, 42L, UPDATE), "ROOM_RETIRED");
        verify(connection).rollback();
        verifyNoInteractions(audit);
    }

    @Test
    void existingCodeRejectedBeforeInsert() throws SQLException {
        login(ADMIN);
        enableTransaction();
        when(rooms.codeExists("A", null)).thenReturn(true);
        assertError(() -> service.create(TOKEN, CREATE), "ROOM_CODE_DUPLICATE");
        verify(rooms, never()).insert(any());
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void concurrentDuplicateAfterPrecheckRollsBack(boolean create) throws SQLException {
        login(ADMIN);
        enableTransaction();
        var conflict = new DuplicateKeyException("uk_d_room_code");
        if (create) {
            when(rooms.insert(any())).thenThrow(conflict);
            assertError(() -> service.create(TOKEN, CREATE), "ROOM_CODE_DUPLICATE");
        } else {
            when(rooms.findByIdForUpdate(42L)).thenReturn(room(ResourceStatus.NORMAL, "旧名称"));
            when(rooms.update(any())).thenThrow(conflict);
            assertError(() -> service.update(TOKEN, 42L, UPDATE), "ROOM_CODE_DUPLICATE");
        }
        verify(connection).rollback();
        verifyNoInteractions(audit);
    }

    @Test
    void absentPortNeverExecutesWriteSql() throws SQLException {
        login(ADMIN);
        enableTransaction();
        service = service(Optional.empty());
        when(rooms.findByIdForUpdate(42L)).thenReturn(room(ResourceStatus.NORMAL, "旧名称"));
        assertError(() -> service.create(TOKEN, CREATE), "AUDIT_UNAVAILABLE");
        assertError(() -> service.update(TOKEN, 42L, UPDATE), "AUDIT_UNAVAILABLE");
        verify(rooms, never()).insert(any());
        verify(rooms, never()).update(any());
        verify(connection, never()).commit();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void auditExceptionOrMissingReceiptRollsBackWrittenRow(boolean create) throws SQLException {
        login(ADMIN);
        enableTransaction();
        if (create) {
            insertedRoom();
            when(audit.append(any())).thenThrow(new IllegalStateException("unavailable"));
            assertError(() -> service.create(TOKEN, CREATE), "AUDIT_UNAVAILABLE");
            verify(rooms).insert(any());
        } else {
            when(rooms.findByIdForUpdate(42L)).thenReturn(room(ResourceStatus.NORMAL, "旧名称"));
            when(rooms.update(any())).thenReturn(1);
            when(rooms.findById(42L)).thenReturn(room(ResourceStatus.NORMAL, "新名称"));
            when(audit.append(any())).thenReturn(0L);
            assertError(() -> service.update(TOKEN, 42L, UPDATE), "AUDIT_UNAVAILABLE");
            verify(rooms).update(any());
        }
        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    private void assertError(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getCode()).isEqualTo(code);
            if ("AUDIT_UNAVAILABLE".equals(code)) {
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            }
        });
    }
}
