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
import com.campus.d.space.domain.Seat;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.SeatInput;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.SeatMapper;
import com.campus.d.space.mapper.SeatQuery;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

@ExtendWith(MockitoExtension.class)
class SeatServiceTest {

    private static final String TOKEN = "Bearer test";
    private static final Role MANAGER = new Role("CLASSROOM_ADMIN", "ROOM", 3L);
    private static final Role STUDENT = new Role("STUDENT", "GLOBAL", null);
    private static final SeatInput INPUT = new SeatInput("001", true, true);
    private static final SeatQuery QUERY = new SeatQuery(null, null, null, null, 1, 20);

    @Mock private RbacClient rbac;
    @Mock private RoomMapper rooms;
    @Mock private SeatMapper seats;
    @Mock private SpaceAuditPort audit;
    @Mock private DataSource source;
    @Mock private Connection connection;
    private SeatService service;

    @BeforeEach
    void setUp() {
        service = service(Optional.of(audit));
    }

    private SeatService service(Optional<SpaceAuditPort> port) {
        return new SeatService(rbac, rooms, seats, new DataSourceTransactionManager(source), port, Optional.empty());
    }

    private void login(Role role) throws SQLException {
        when(rbac.me(TOKEN)).thenReturn(new Viewer(12L, 8L, List.of(role)));
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
    }

    private Room room(ResourceStatus status) {
        Room room = new Room();
        room.setId(3L);
        room.setRoomCode("R1");
        room.setRoomName("一教");
        room.setDepartmentId(8L);
        room.setStatus(status);
        return room;
    }

    private Seat seat(long id, String no) {
        Seat seat = new Seat();
        seat.setId(id);
        seat.setRoomId(3L);
        seat.setSeatNo(no);
        seat.setHasFixedSocket(true);
        seat.setHasTrackSocket(true);
        seat.setStatus(ResourceStatus.NORMAL);
        seat.setCreatedAt(LocalDateTime.of(2026, 12, 15, 9, 0));
        seat.setUpdatedAt(seat.getCreatedAt());
        return seat;
    }

    private void error(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(code));
    }

    @Test
    void readsOnlyParentScopedRowsAndIncludesRoomSummary() throws SQLException {
        login(STUDENT);
        when(rooms.findById(3L)).thenReturn(room(ResourceStatus.NORMAL));
        Seat seat = seat(9, "001");
        when(seats.search(3L, QUERY)).thenReturn(List.of(seat));
        when(seats.count(3L, QUERY)).thenReturn(1L);
        when(seats.findById(9L)).thenReturn(seat);
        var page = service.list(TOKEN, ViewMode.PUBLIC, 3L, QUERY);
        assertThat(page.total()).isEqualTo(1);
        assertThat(page.items().get(0).seatNo()).isEqualTo("001");
        var detail = service.get(TOKEN, ViewMode.PUBLIC, 9L);
        assertThat(detail.roomStatus()).isEqualTo(ResourceStatus.NORMAL);
        assertThat(detail.departmentId()).isEqualTo(8L);
        assertThat(detail.roomCode()).isEqualTo("R1");
        assertThat(detail.roomName()).isEqualTo("一教");
    }

    @Test
    void studentCannotUseOtherDepartmentOrMissingResource() throws SQLException {
        login(STUDENT);
        Room other = room(ResourceStatus.NORMAL);
        other.setDepartmentId(9L);
        when(rooms.findById(3L)).thenReturn(other);
        when(seats.findById(9L)).thenReturn(seat(9, "001"));
        error(() -> service.list(TOKEN, ViewMode.PUBLIC, 3L, QUERY), "AUTH_FORBIDDEN");
        error(() -> service.get(TOKEN, ViewMode.PUBLIC, 9L), "AUTH_FORBIDDEN");
        error(() -> service.get(TOKEN, ViewMode.PUBLIC, 10L), "SEAT_NOT_FOUND");
        error(() -> service.list(TOKEN, ViewMode.PUBLIC, 4L, QUERY), "ROOM_NOT_FOUND");
        verify(seats, never()).search(any(), any());
        verify(seats, never()).count(any(), any());
    }

    @Test
    void wrongRoomGrantDeniesAllWrites() throws SQLException {
        login(new Role("CLASSROOM_ADMIN", "ROOM", 7L));
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        when(seats.findById(9L)).thenReturn(seat(9, "001"));
        error(() -> service.create(TOKEN, 3L, INPUT), "AUTH_FORBIDDEN");
        error(() -> service.batch(TOKEN, 3L, List.of(INPUT)), "AUTH_FORBIDDEN");
        error(() -> service.update(TOKEN, 9L, INPUT), "AUTH_FORBIDDEN");
        verify(seats, never()).insertSeats(any(), any());
        verify(seats, never()).findByIdForUpdate(any());
        verifyNoInteractions(audit);
    }

    @Test
    void rejectsRetiredRoomAndSeat() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.RETIRED), room(ResourceStatus.NORMAL));
        error(() -> service.create(TOKEN, 3L, INPUT), "ROOM_RETIRED");
        Seat retired = seat(9, "001");
        retired.setStatus(ResourceStatus.RETIRED);
        when(seats.findById(9L)).thenReturn(seat(9, "001"));
        when(seats.findByIdForUpdate(9L)).thenReturn(retired);
        error(() -> service.update(TOKEN, 9L, INPUT), "SEAT_RETIRED");
        verify(seats, never()).update(any(), any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void singleCreateUsesActualIdAndBothSockets() throws SQLException {
        login(new Role("OPERATION_ADMIN", "GLOBAL", null));
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.DISABLED));
        when(seats.insertSeats(3L, List.of(INPUT))).thenReturn(1);
        when(seats.findByNumbers(3L, List.of("001"))).thenReturn(List.of()).thenReturn(List.of(seat(19, "001")));
        when(audit.append(any())).thenReturn(1L);
        var result = service.create(TOKEN, 3L, INPUT);
        assertThat(result.id()).isEqualTo(19L);
        assertThat(result.hasFixedSocket()).isTrue();
        assertThat(result.hasTrackSocket()).isTrue();
        assertThat(result.status()).isEqualTo(ResourceStatus.NORMAL);
        verify(connection).commit();
    }

    @Test
    void atomicBatchPreservesBinaryNumbersAndRecordsOneRoomSummary() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        var numbers = List.of("A", "a", "A ", "001", "1");
        var items = numbers.stream().map(n -> new SeatInput(n, true, true)).toList();
        when(seats.findByNumbers(3L, numbers)).thenReturn(List.of()).thenReturn(List.of(
                seat(81, "a"), seat(80, "A"), seat(90, "1"), seat(82, "A "), seat(87, "001")));
        when(seats.insertSeats(3L, items)).thenReturn(5);
        when(audit.append(any())).thenReturn(2L);
        var result = service.batch(TOKEN, 3L, items);
        assertThat(result.items()).extracting("seatNo").containsExactlyElementsOf(numbers);
        var event = ArgumentCaptor.forClass(SpaceAuditPort.Event.class);
        verify(audit).append(event.capture());
        assertThat(event.getValue().detail()).isEqualTo("批量登记座位 5 个");
        assertThat(event.getValue().roomId()).isEqualTo(3L);
        assertThat(event.getValue().operatorId()).isEqualTo(12L);
        verify(connection).commit();
    }

    @Test
    void fullBatchRollsBackWhenAuditFails() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        var numbers = IntStream.range(0, 200).mapToObj(Integer::toString).toList();
        var items = numbers.stream().map(n -> new SeatInput(n, true, true)).toList();
        var saved = IntStream.range(0, 200).mapToObj(i -> seat(100000L + i, Integer.toString(i))).toList();
        when(seats.findByNumbers(3L, numbers)).thenReturn(List.of()).thenReturn(saved);
        when(seats.insertSeats(3L, items)).thenReturn(200);
        when(audit.append(any())).thenThrow(new IllegalStateException());
        error(() -> service.batch(TOKEN, 3L, items), "AUDIT_UNAVAILABLE");
        var order = inOrder(seats, audit, connection);
        order.verify(seats).insertSeats(3L, items);
        order.verify(audit).append(any());
        order.verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @Test
    void fullBatchWithWidelySpacedIdsRecordsCountOnly() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        var numbers = IntStream.range(0, 200).mapToObj(Integer::toString).toList();
        var items = numbers.stream().map(n -> new SeatInput(n, true, true)).toList();
        var saved = IntStream.range(0, 200).mapToObj(i -> seat(100000L + 1000000000000L * i, Integer.toString(i))).toList();
        when(seats.findByNumbers(3L, numbers)).thenReturn(List.of()).thenReturn(saved);
        when(seats.insertSeats(3L, items)).thenReturn(200);
        when(audit.append(any())).thenReturn(1L);
        assertThat(service.batch(TOKEN, 3L, items).items()).hasSize(200);
        var event = ArgumentCaptor.forClass(SpaceAuditPort.Event.class);
        verify(audit).append(event.capture());
        assertThat(event.getValue().detail()).isEqualTo("批量登记座位 200 个");
        verify(connection).commit();
    }

    @Test
    void updateConflictAfterPrecheckRollsBack() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        when(seats.findById(9L)).thenReturn(seat(9, "002"));
        when(seats.findByIdForUpdate(9L)).thenReturn(seat(9, "002"));
        when(seats.update(9L, 3L, INPUT)).thenThrow(new DuplicateKeyException("conflict"));
        error(() -> service.update(TOKEN, 9L, INPUT), "SEAT_NO_DUPLICATE");
        verify(connection).rollback();
        verifyNoInteractions(audit);
    }

    @Test
    void duplicateInBatchOrDatabaseRejectedBeforeWrite() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        when(seats.findByNumbers(3L, List.of("001"))).thenReturn(List.of(seat(9, "001")));
        error(() -> service.batch(TOKEN, 3L, List.of(INPUT, INPUT)), "SEAT_NO_DUPLICATE");
        error(() -> service.create(TOKEN, 3L, INPUT), "SEAT_NO_DUPLICATE");
        verify(seats, never()).insertSeats(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void concurrentDuplicateRollsBack() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        when(seats.insertSeats(3L, List.of(INPUT))).thenThrow(new DuplicateKeyException("conflict"));
        error(() -> service.batch(TOKEN, 3L, List.of(INPUT)), "SEAT_NO_DUPLICATE");
        verify(connection).rollback();
        verifyNoInteractions(audit);
    }

    @Test
    void updateLocksRoomThenSeatAndExcludesSelf() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        Seat current = seat(9, "001");
        current.setStatus(ResourceStatus.DISABLED);
        when(seats.findById(9L)).thenReturn(current);
        when(seats.findByIdForUpdate(9L)).thenReturn(current);
        when(seats.findByNumbers(3L, List.of("001"))).thenReturn(List.of(current));
        when(seats.update(9L, 3L, INPUT)).thenReturn(1);
        when(audit.append(any())).thenReturn(2L);
        var result = service.update(TOKEN, 9L, INPUT);
        assertThat(result.status()).isEqualTo(ResourceStatus.DISABLED);
        var order = inOrder(rooms, seats, audit, connection);
        order.verify(rooms).findByIdForUpdate(3L);
        order.verify(seats).findByIdForUpdate(9L);
        order.verify(seats).update(9L, 3L, INPUT);
        order.verify(audit).append(any());
        order.verify(connection).commit();
    }

    @Test
    void changedParentOrTakenNumberCannotBeUpdated() throws SQLException {
        login(MANAGER);
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        Seat current = seat(9, "002");
        Seat moved = seat(9, "002");
        moved.setRoomId(4L);
        when(seats.findById(9L)).thenReturn(current);
        when(seats.findByIdForUpdate(9L)).thenReturn(moved, current);
        when(seats.findByNumbers(3L, List.of("001"))).thenReturn(List.of(seat(8, "001")));
        error(() -> service.update(TOKEN, 9L, INPUT), "AUTH_FORBIDDEN");
        error(() -> service.update(TOKEN, 9L, INPUT), "SEAT_NO_DUPLICATE");
        verify(seats, never()).update(any(), any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void noAuditDependencyPreventsEveryWrite() throws SQLException {
        login(MANAGER);
        service = service(Optional.empty());
        when(rooms.findByIdForUpdate(3L)).thenReturn(room(ResourceStatus.NORMAL));
        when(seats.findById(9L)).thenReturn(seat(9, "001"));
        when(seats.findByIdForUpdate(9L)).thenReturn(seat(9, "001"));
        error(() -> service.create(TOKEN, 3L, INPUT), "AUDIT_UNAVAILABLE");
        error(() -> service.batch(TOKEN, 3L, List.of(INPUT)), "AUDIT_UNAVAILABLE");
        error(() -> service.update(TOKEN, 9L, INPUT), "AUDIT_UNAVAILABLE");
        verify(seats, never()).insertSeats(any(), any());
        verify(seats, never()).update(any(), any(), any());
        verify(connection, never()).commit();
    }

    @ParameterizedTest
    @CsvSource({"NORMAL, DISABLED", "DISABLED, RETIRED", "RETIRED, NORMAL"})
    void internalSeatSnapshotKeepsIndependentStatesInReadOnlyTransaction(
            ResourceStatus seatStatus, ResourceStatus roomStatus) throws SQLException {
        when(source.getConnection()).thenReturn(connection);
        Seat seat = seat(9, "001");
        seat.setStatus(seatStatus);
        when(seats.findById(9L)).thenReturn(seat);
        when(rooms.findById(3L)).thenReturn(room(roomStatus));

        var snapshot = service.getInternalSeatSnapshot(9L);

        assertThat(snapshot.id()).isEqualTo(9L);
        assertThat(snapshot.seatNo()).isEqualTo("001");
        assertThat(snapshot.status()).isEqualTo(seatStatus);
        assertThat(snapshot.roomId()).isEqualTo(3L);
        assertThat(snapshot.roomStatus()).isEqualTo(roomStatus);
        assertThat(snapshot.roomCode()).isEqualTo("R1");
        assertThat(snapshot.roomName()).isEqualTo("一教");
        assertThat(snapshot.departmentId()).isEqualTo(8L);
        var order = inOrder(connection, seats, rooms);
        order.verify(connection).setReadOnly(true);
        order.verify(seats).findById(9L);
        order.verify(rooms).findById(3L);
        order.verify(connection).commit();
        verifyNoInteractions(rbac, audit);
    }

    @Test
    void missingInternalSeatDoesNotLoadRoom() throws SQLException {
        when(source.getConnection()).thenReturn(connection);
        error(() -> service.getInternalSeatSnapshot(9L), "SEAT_NOT_FOUND");
        verify(connection).rollback();
        verifyNoInteractions(rooms, rbac, audit);
    }

    @Test
    void missingParentPreventsPartialSeatSnapshot() throws SQLException {
        when(source.getConnection()).thenReturn(connection);
        when(seats.findById(9L)).thenReturn(seat(9, "001"));
        error(() -> service.getInternalSeatSnapshot(9L), "SEAT_NOT_FOUND");
        verify(connection).rollback();
        verifyNoInteractions(rbac, audit);
    }
}
