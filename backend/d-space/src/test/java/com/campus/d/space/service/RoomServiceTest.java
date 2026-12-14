package com.campus.d.space.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.campus.common.exception.ApiException;
import com.campus.d.space.client.RbacClient;
import com.campus.d.space.client.RbacClient.Role;
import com.campus.d.space.client.RbacClient.Viewer;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.RoomOpeningTime;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.SeatSummaryDTO;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.RoomOpeningTimeMapper;
import com.campus.d.space.mapper.RoomQuery;
import com.campus.d.space.mapper.RoomScope;
import com.campus.d.space.mapper.SeatMapper;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class RoomServiceTest {

    private static final String TOKEN = "Bearer test";
    private static final Role STUDENT = new Role("STUDENT", "GLOBAL", null);
    private static final RoomQuery QUERY = new RoomQuery(null, null, null, null, null, null, null, 2, 20);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 15, 8, 0);

    @Mock private RbacClient rbac;
    @Mock private RoomMapper rooms;
    @Mock private SeatMapper seats;
    @Mock private RoomOpeningTimeMapper times;
    @Mock private PlatformTransactionManager transactions;
    private RoomService service;

    @BeforeEach
    void setUp() {
        service = new RoomService(rbac, rooms, seats, times, transactions, Optional.empty(), Optional.empty());
    }

    private void login(Role... roles) {
        when(rbac.me(TOKEN)).thenReturn(new Viewer(1L, 3L, List.of(roles)));
    }

    private void allowRead() {
        when(rbac.departments()).thenAnswer(invocation -> {
            verifyNoInteractions(transactions);
            return Map.of(3L, "计算机学院");
        });
        when(transactions.getTransaction(any())).thenAnswer(invocation -> {
            assertThat(invocation.getArgument(0, TransactionDefinition.class).isReadOnly()).isTrue();
            return new SimpleTransactionStatus();
        });
    }

    private Room room(Long department, ResourceStatus status) {
        Room room = new Room();
        room.setId(42L);
        room.setDepartmentId(department);
        room.setStatus(status);
        room.setCreatedAt(NOW);
        room.setUpdatedAt(NOW);
        return room;
    }

    @Test
    void publicListUsesTrustedDepartmentForBothQueries() {
        login(STUDENT);
        allowRead();
        var scope = new RoomScope(RoomScope.Kind.PUBLIC, 3L, Set.of());
        when(rooms.search(QUERY, scope)).thenReturn(List.of(room(3L, ResourceStatus.NORMAL)));
        when(rooms.count(QUERY, scope)).thenReturn(21L);
        var page = service.list(TOKEN, ViewMode.PUBLIC, QUERY);
        assertThat(page.total()).isEqualTo(21);
        assertThat(page.items().get(0).departmentName()).isEqualTo("计算机学院");
    }

    @Test
    void classroomAdminOnlyUsesOwnRoomGrantsAndPreservesTotalOnOverflowPage() {
        login(new Role("CLASSROOM_ADMIN", "ROOM", 5L), new Role("CLASSROOM_ADMIN", "ROOM", 8L),
                new Role("TEACHER", "ROOM", 9L), STUDENT);
        allowRead();
        var scope = new RoomScope(RoomScope.Kind.ROOM_IDS, null, Set.of(5L, 8L));
        when(rooms.count(QUERY, scope)).thenReturn(2L);
        var page = service.list(TOKEN, ViewMode.ADMIN, QUERY);
        verify(rooms).search(QUERY, scope);
        assertThat(page.items()).isEmpty();
        assertThat(page.total()).isEqualTo(2);
    }

    @Test
    void mismatchedRolesAndRestrictedViewsNeverStartTransaction() {
        login(STUDENT, new Role("CLASSROOM_ADMIN", "GLOBAL", null), new Role("SUPER_ADMIN", "ROOM", 1L));
        assertThatThrownBy(() -> service.list(TOKEN, ViewMode.ADMIN, QUERY)).isInstanceOf(ApiException.class);
        var disabled = new RoomQuery(null, null, null, null, null, ResourceStatus.DISABLED, null, 1, 20);
        assertThatThrownBy(() -> service.list(TOKEN, ViewMode.PUBLIC, disabled)).isInstanceOf(ApiException.class);
        login(new Role("TEACHER", "GLOBAL", null));
        assertThatThrownBy(() -> service.get(TOKEN, ViewMode.PUBLIC, 42L)).isInstanceOf(ApiException.class);
        verifyNoInteractions(transactions, rooms, seats, times);
    }

    @Test
    void studentCannotReadOtherDepartmentOrDisabledRoom() {
        login(STUDENT);
        when(rbac.departments()).thenReturn(Map.of());
        when(transactions.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        when(rooms.findById(42L)).thenReturn(room(4L, ResourceStatus.NORMAL), room(null, ResourceStatus.DISABLED));
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> service.get(TOKEN, ViewMode.PUBLIC, 42L)).isInstanceOfSatisfying(
                    ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("AUTH_FORBIDDEN"));
        }
        verifyNoInteractions(seats, times);
    }

    @Test
    void detailChecksSpecificRoomBeforeLoadingChildren() {
        login(new Role("CLASSROOM_ADMIN", "ROOM", 7L));
        allowRead();
        when(rooms.findById(42L)).thenReturn(room(null, ResourceStatus.NORMAL));
        assertThatThrownBy(() -> service.get(TOKEN, ViewMode.ADMIN, 42L)).isInstanceOfSatisfying(
                ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("AUTH_FORBIDDEN"));
        verifyNoInteractions(seats, times);
    }

    @Test
    void globalAdminCanReadRetiredRoomAndSummary() {
        login(new Role("OPERATION_ADMIN", "GLOBAL", null));
        allowRead();
        when(rooms.findById(42L)).thenReturn(room(null, ResourceStatus.RETIRED));
        when(seats.summarizeByRoomId(42L)).thenReturn(new SeatSummaryDTO(3, 2, 1, 0));
        RoomOpeningTime slot = new RoomOpeningTime();
        slot.setRoomId(42L);
        slot.setOpenTime(LocalTime.of(8, 0, 15));
        slot.setIsEnabled(false);
        slot.setCreatedAt(NOW);
        slot.setUpdatedAt(NOW);
        when(times.findByRoomId(42L)).thenReturn(List.of(slot));
        var detail = service.get(TOKEN, ViewMode.ADMIN, 42L);
        assertThat(detail.departmentName()).isNull();
        assertThat(detail.createdAt().toString()).isEqualTo("2026-12-15T08:00+08:00");
        assertThat(detail.seatSummary().normalSeats()).isEqualTo(2);
        assertThat(detail.openingTimes().get(0).isEnabled()).isFalse();
        assertThat(detail.openingTimes().get(0).openTime()).isEqualTo(LocalTime.of(8, 0, 15));
    }

    @Test
    void missingRoomDoesNotReadChildren() {
        login(STUDENT);
        allowRead();
        assertThatThrownBy(() -> service.get(TOKEN, ViewMode.PUBLIC, 42L)).isInstanceOfSatisfying(
                ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("ROOM_NOT_FOUND"));
        verifyNoInteractions(seats, times);
    }

    @Test
    void failedDirectoryLookupPreventsDatabaseAccess() {
        login(STUDENT);
        when(rbac.departments()).thenThrow(ApiException.forbidden());
        assertThatThrownBy(() -> service.list(TOKEN, ViewMode.PUBLIC, QUERY)).isInstanceOf(ApiException.class);
        verifyNoInteractions(transactions, rooms, seats, times);
    }

    @ParameterizedTest
    @EnumSource(ResourceStatus.class)
    void internalRoomSnapshotReadsAllChildrenInOneReadOnlyTransaction(ResourceStatus status) {
        var tx = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenAnswer(call -> {
            assertThat(call.getArgument(0, TransactionDefinition.class).isReadOnly()).isTrue();
            return tx;
        });
        Room room = room(4L, status);
        room.setCapacity(50);
        when(rooms.findById(42L)).thenReturn(room);
        var summary = new SeatSummaryDTO(3, 1, 1, 1);
        when(seats.summarizeByRoomId(42L)).thenReturn(summary);
        RoomOpeningTime slot = new RoomOpeningTime();
        slot.setRoomId(42L);
        slot.setWeekday(7);
        slot.setOpenTime(LocalTime.of(8, 0, 15));
        slot.setCloseTime(LocalTime.NOON);
        slot.setIsEnabled(false);
        slot.setCreatedAt(NOW);
        slot.setUpdatedAt(NOW);
        when(times.findByRoomId(42L)).thenReturn(List.of(slot));

        var snapshot = service.getInternalRoomSnapshot(42L);

        assertThat(snapshot.id()).isEqualTo(42L);
        assertThat(snapshot.status()).isEqualTo(status);
        assertThat(snapshot.capacity()).isEqualTo(50);
        assertThat(snapshot.departmentId()).isEqualTo(4L);
        assertThat(snapshot.departmentName()).isNull();
        assertThat(snapshot.seatSummary()).isEqualTo(summary);
        assertThat(snapshot.openingTimes()).singleElement().satisfies(item -> {
            assertThat(item.weekday()).isEqualTo(7);
            assertThat(item.openTime()).isEqualTo(LocalTime.of(8, 0, 15));
            assertThat(item.closeTime()).isEqualTo(LocalTime.NOON);
            assertThat(item.isEnabled()).isFalse();
        });
        var order = inOrder(transactions, rooms, seats, times);
        order.verify(transactions).getTransaction(any());
        order.verify(rooms).findById(42L);
        order.verify(seats).summarizeByRoomId(42L);
        order.verify(times).findByRoomId(42L);
        order.verify(transactions).commit(tx);
        verifyNoInteractions(rbac);
    }

    @Test
    void missingInternalRoomStopsBeforeLoadingChildren() {
        var tx = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(tx);
        assertThatThrownBy(() -> service.getInternalRoomSnapshot(42L)).isInstanceOfSatisfying(
                ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("ROOM_NOT_FOUND"));
        verify(transactions).rollback(tx);
        verifyNoInteractions(rbac, seats, times);
    }
}
