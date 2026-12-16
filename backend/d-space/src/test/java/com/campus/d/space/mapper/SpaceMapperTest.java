package com.campus.d.space.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.campus.d.space.config.SpaceConfig;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.RoomType;
import com.campus.d.space.dto.OpeningTimeSlotInput;
import com.campus.d.space.dto.SeatInput;
import com.campus.d.space.dto.SeatSummaryDTO;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class SpaceMapperTest {

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final Connection connection = mock(Connection.class);
    private final PreparedStatement statement = mock(PreparedStatement.class);
    private final ResultSet rows = mock(ResultSet.class);

    @BeforeEach
    void setUp() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.getResultSet()).thenReturn(rows);
        when(statement.getUpdateCount()).thenReturn(-1);

        Configuration configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setConfiguration(configuration);
        factory.setDataSource(dataSource);
        factory.setMapperLocations(context.getResources("classpath*:/mapper/*.xml"));
        context.getBeanFactory().registerSingleton("sqlSessionFactory", factory.getObject());
        context.register(SpaceConfig.class);
        context.refresh();
    }

    @AfterEach
    void close() {
        context.close();
    }

    @Test
    void roomMapsEnumsNullableDepartmentAndLocalTimestamp() throws SQLException {
        columns("room_code", "room_type", "status", "department_id", "created_at");
        when(rows.next()).thenReturn(true, false);
        when(rows.getString("room_code")).thenReturn("A-01");
        when(rows.getString("room_type")).thenReturn("LIBRARY_STUDY");
        when(rows.getString("status")).thenReturn("DISABLED");
        when(rows.wasNull()).thenReturn(true);
        LocalDateTime created = LocalDateTime.of(2026, 12, 8, 9, 0);
        when(rows.getObject("created_at", LocalDateTime.class)).thenReturn(created);

        var room = context.getBean(RoomMapper.class).findById(42L);

        assertQuery(42L, "FROM d_room WHERE id = ?");
        assertThat(room.getRoomCode()).isEqualTo("A-01");
        assertThat(room.getRoomType()).isEqualTo(RoomType.LIBRARY_STUDY);
        assertThat(room.getStatus()).isEqualTo(ResourceStatus.DISABLED);
        assertThat(room.getDepartmentId()).isNull();
        assertThat(room.getCreatedAt()).isEqualTo(created);
    }

    @Test
    void seatsKeepLeadingZeroesAndIndependentSocketFlags() throws SQLException {
        columns("seat_no", "has_fixed_socket", "has_track_socket");
        when(rows.next()).thenReturn(true, false);
        when(rows.getString("seat_no")).thenReturn("001");
        when(rows.getBoolean("has_fixed_socket")).thenReturn(true);
        when(rows.getBoolean("has_track_socket")).thenReturn(false);

        var seats = context.getBean(SeatMapper.class).findByRoomId(17L);

        assertQuery(17L, "FROM d_seat WHERE room_id = ? ORDER BY seat_no ASC, id ASC");
        assertThat(seats).singleElement().satisfies(seat -> {
            assertThat(seat.getSeatNo()).isEqualTo("001");
            assertThat(seat.getHasFixedSocket()).isTrue();
            assertThat(seat.getHasTrackSocket()).isFalse();
        });
    }

    @Test
    void openingTimesKeepSecondsAndDisabledSlots() throws SQLException {
        columns("open_time", "close_time", "is_enabled");
        when(rows.next()).thenReturn(true, false);
        when(rows.getObject("open_time", LocalTime.class)).thenReturn(LocalTime.of(8, 15, 30));
        when(rows.getObject("close_time", LocalTime.class)).thenReturn(LocalTime.NOON);
        when(rows.getBoolean("is_enabled")).thenReturn(false);

        var slots = context.getBean(RoomOpeningTimeMapper.class).findByRoomId(19L);

        assertQuery(19L, "FROM d_room_opening_time WHERE room_id = ? ORDER BY weekday ASC, open_time ASC, id ASC");
        assertThat(slots).singleElement().satisfies(slot -> {
            assertThat(slot.getOpenTime()).isEqualTo(LocalTime.of(8, 15, 30));
            assertThat(slot.getCloseTime()).isEqualTo(LocalTime.NOON);
            assertThat(slot.getIsEnabled()).isFalse();
        });
    }

    @Test
    void missingSeatReturnsNull() throws SQLException {
        columns("id");
        assertThat(context.getBean(SeatMapper.class).findById(91L)).isNull();
        assertQuery(91L, "FROM d_seat WHERE id = ?");
    }

    @Test
    void missingOpeningTimeReturnsNull() throws SQLException {
        columns("id");
        assertThat(context.getBean(RoomOpeningTimeMapper.class).findById(92L)).isNull();
        assertQuery(92L, "FROM d_room_opening_time WHERE id = ?");
    }

    @Test
    void searchBindsScopeSeparatelyFromFiltersAndUsesLongOffset() throws SQLException {
        columns("id");
        var query = new RoomQuery("邯郸", "A", -1, RoomType.CLASSROOM, 8L,
                ResourceStatus.DISABLED, "101", Integer.MAX_VALUE, 100);
        var scope = new RoomScope(RoomScope.Kind.ROOM_IDS, null, Set.of(42L));

        assertThat(context.getBean(RoomMapper.class).search(query, scope)).isEmpty();

        assertThat(preparedSql()).endsWith("FROM d_room WHERE id IN ( ? ) AND campus = ? AND building = ? "
                + "AND floor = ? AND room_type = ? AND department_id = ? AND status = ? "
                + "AND (LOCATE(?, room_code) > 0 OR LOCATE(?, room_name) > 0) ORDER BY id ASC LIMIT ? OFFSET ?");
        verify(statement).setLong(1, 42L);
        verify(statement).setString(2, "邯郸");
        verify(statement).setString(3, "A");
        verify(statement).setInt(4, -1);
        verify(statement).setString(5, "CLASSROOM");
        verify(statement).setLong(6, 8L);
        verify(statement).setString(7, "DISABLED");
        verify(statement).setString(8, "101");
        verify(statement).setString(9, "101");
        verify(statement).setInt(10, 100);
        verify(statement).setLong(11, 214748364600L);
    }

    @Test
    void publicScopeIntersectsRequestedDepartmentWithTrustedDepartment() throws SQLException {
        columns("id");
        var query = new RoomQuery(null, null, null, null, 9L, null, null, 1, 20);
        var scope = new RoomScope(RoomScope.Kind.PUBLIC, 3L, null);
        context.getBean(RoomMapper.class).search(query, scope);

        assertThat(preparedSql()).contains("WHERE (department_id IS NULL OR department_id = ? ) "
                + "AND status = 'NORMAL' AND department_id = ?");
        verify(statement).setLong(1, 3L);
        verify(statement).setLong(2, 9L);
        verify(statement).setLong(4, 0L);
    }

    @Test
    void countAndSearchApplyIdenticalRestrictionsEvenWithoutGrants() {
        var query = new RoomQuery(null, null, null, null, null, null, "A", 2, 20);
        assertConditions(query, null, "1 = 0");
        assertConditions(query, new RoomScope(null, null, null), "1 = 0");
        assertConditions(query, new RoomScope(RoomScope.Kind.ROOM_IDS, null, Set.of()), "1 = 0");
        assertConditions(query, new RoomScope(RoomScope.Kind.ROOM_IDS, null, Set.of(1L, 2L)), "id IN ( ? , ? )");
        assertConditions(query, new RoomScope(RoomScope.Kind.PUBLIC, null, null),
                "(department_id IS NULL ) AND status = 'NORMAL'");
        assertConditions(query, new RoomScope(RoomScope.Kind.ALL, null, null), "1 = 1");
    }

    private void assertConditions(RoomQuery query, RoomScope scope, String restriction) {
        var config = context.getBean(SqlSessionFactory.class).getConfiguration();
        var params = new HashMap<String, Object>();
        params.put("query", query);
        params.put("scope", scope);
        String namespace = RoomMapper.class.getName();
        String search = config.getMappedStatement(namespace + ".search").getBoundSql(params)
                .getSql().replaceAll("\\s+", " ").trim();
        String count = config.getMappedStatement(namespace + ".count").getBoundSql(params)
                .getSql().replaceAll("\\s+", " ").trim();
        String conditions = " FROM d_room WHERE " + restriction
                + " AND (LOCATE(?, room_code) > 0 OR LOCATE(?, room_name) > 0)";
        assertThat(count).isEqualTo("SELECT COUNT(*)" + conditions);
        assertThat(search).endsWith(conditions + " ORDER BY id ASC LIMIT ? OFFSET ?");
    }

    @ParameterizedTest
    @CsvSource({"0,0,0,0", "6,3,2,1"})
    void summaryCountsAllStatusesWithoutGrouping(long total, long normal, long disabled, long retired)
            throws SQLException {
        columns("total_seats", "normal_seats", "disabled_seats", "retired_seats");
        when(rows.next()).thenReturn(true, false);
        when(rows.getLong("total_seats")).thenReturn(total);
        when(rows.getLong("normal_seats")).thenReturn(normal);
        when(rows.getLong("disabled_seats")).thenReturn(disabled);
        when(rows.getLong("retired_seats")).thenReturn(retired);

        var summary = context.getBean(SeatMapper.class).summarizeByRoomId(42L);

        assertThat(summary).isEqualTo(new SeatSummaryDTO(total, normal, disabled, retired));
        verify(statement).setLong(1, 42L);
        assertThat(preparedSql()).isEqualTo("SELECT COUNT(*) AS total_seats, "
                + "COUNT(CASE WHEN status = 'NORMAL' THEN 1 END) AS normal_seats, "
                + "COUNT(CASE WHEN status = 'DISABLED' THEN 1 END) AS disabled_seats, "
                + "COUNT(CASE WHEN status = 'RETIRED' THEN 1 END) AS retired_seats "
                + "FROM d_seat WHERE room_id = ?");
    }

    @Test
    void locksCurrentRoomBeforeCheckingStatus() throws SQLException {
        columns("id");
        context.getBean(RoomMapper.class).findByIdForUpdate(42L);
        assertQuery(42L, "FROM d_room WHERE id = ? FOR UPDATE");
    }

    @Test
    void codeCheckExcludesEditedId() throws SQLException {
        columns("exists");
        when(rows.next()).thenReturn(true, false);
        when(rows.getBoolean("exists")).thenReturn(true);
        assertThat(context.getBean(RoomMapper.class).codeExists("A", 42L)).isTrue();
        assertThat(preparedSql()).contains("WHERE room_code = ? AND id <> ?");
        verify(statement).setString(1, "A");
        verify(statement).setLong(2, 42L);
    }

    @Test
    void updateGuardsRetirementAndNeverSetsStatusOrId() throws SQLException {
        Room room = new Room();
        room.setId(42L);
        room.setRoomCode("A");
        room.setRoomName("新名称");
        room.setCampus("江湾");
        room.setRoomType(RoomType.CLASSROOM);
        room.setCapacity(30);
        when(statement.getUpdateCount()).thenReturn(1);
        assertThat(context.getBean(RoomMapper.class).update(room)).isEqualTo(1);
        assertThat(preparedSql()).isEqualTo("UPDATE d_room SET room_code = ?, room_name = ?, campus = ?, "
                + "building = ?, floor = ?, room_type = ?, department_id = ?, capacity = ? "
                + "WHERE id = ? AND status != 'RETIRED'");
        verify(statement).setLong(9, 42L);
        verify(statement).setNull(4, Types.OTHER);
        verify(statement).setNull(5, Types.OTHER);
        verify(statement).setNull(7, Types.OTHER);
    }

    @Test
    void insertUsesGeneratedIdAndDatabaseStatusDefault() throws SQLException {
        Room room = new Room();
        room.setRoomCode("A");
        room.setRoomName("新名称");
        room.setCampus("江湾");
        room.setRoomType(RoomType.CLASSROOM);
        room.setCapacity(30);
        when(connection.prepareStatement(anyString(), org.mockito.ArgumentMatchers.eq(java.sql.Statement.RETURN_GENERATED_KEYS)))
                .thenReturn(statement);
        when(statement.getUpdateCount()).thenReturn(1);
        when(statement.getGeneratedKeys()).thenReturn(rows);
        columns("GENERATED_KEY");
        when(rows.next()).thenReturn(true, false);
        when(rows.getLong(1)).thenReturn(42L);
        assertThat(context.getBean(RoomMapper.class).insert(room)).isEqualTo(1);
        assertThat(room.getId()).isEqualTo(42L);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(connection).prepareStatement(sql.capture(), org.mockito.ArgumentMatchers.eq(java.sql.Statement.RETURN_GENERATED_KEYS));
        assertThat(sql.getValue()).contains("INSERT INTO d_room (room_code, room_name").doesNotContain("status");
    }

    @Test
    void seatPageAndCountUseSameFiltersWithFalseAndLargeOffset() throws SQLException {
        var query = new SeatQuery(false, true, ResourceStatus.DISABLED, "001", Integer.MAX_VALUE, 100);
        columns("id");
        context.getBean(SeatMapper.class).search(3L, query);
        String where = "FROM d_seat WHERE room_id = ? AND has_fixed_socket = ? AND has_track_socket = ? "
                + "AND status = ? AND seat_no = ?";
        assertThat(preparedSql()).endsWith(where + " ORDER BY seat_no ASC, id ASC LIMIT ? OFFSET ?");
        verify(statement).setLong(1, 3L);
        verify(statement).setBoolean(2, false);
        verify(statement).setBoolean(3, true);
        verify(statement).setString(4, "DISABLED");
        verify(statement).setString(5, "001");
        verify(statement).setLong(7, 214748364600L);
        var config = context.getBean(SqlSessionFactory.class).getConfiguration();
        var count = config.getMappedStatement(SeatMapper.class.getName() + ".count")
                .getBoundSql(Map.of("roomId", 3L, "query", query));
        assertThat(count.getSql().replaceAll("\\s+", " ").trim()).isEqualTo("SELECT COUNT(*) " + where);
    }

    @Test
    void batchInsertBindsBothRowsInOneStatementWithoutStatus() throws SQLException {
        when(statement.getUpdateCount()).thenReturn(2);
        int rowsWritten = context.getBean(SeatMapper.class).insertSeats(3L,
                List.of(new SeatInput("001", false, true), new SeatInput("1 ", true, false)));
        assertThat(rowsWritten).isEqualTo(2);
        assertThat(preparedSql()).startsWith("INSERT INTO d_seat (room_id, seat_no, has_fixed_socket, has_track_socket)")
                .contains("VALUES").doesNotContain("status");
        verify(statement).setLong(1, 3L);
        verify(statement).setString(2, "001");
        verify(statement).setBoolean(3, false);
        verify(statement).setBoolean(4, true);
        verify(statement).setLong(5, 3L);
        verify(statement).setString(6, "1 ");
        verify(statement).setBoolean(7, true);
        verify(statement).setBoolean(8, false);
    }

    @Test
    void numberLookupIsScopedToRoom() throws SQLException {
        columns("id");
        context.getBean(SeatMapper.class).findByNumbers(3L, List.of("001", "A"));
        assertThat(preparedSql()).endsWith("FROM d_seat WHERE room_id = ? AND seat_no IN ( ? , ? )");
        verify(statement).setLong(1, 3L);
        verify(statement).setString(2, "001");
        verify(statement).setString(3, "A");
    }

    @Test
    void locksSeatAndDoesNotFilterOutRetiredRows() throws SQLException {
        columns("id");
        context.getBean(SeatMapper.class).findByIdForUpdate(9L);
        assertQuery(9L, "FROM d_seat WHERE id = ? FOR UPDATE");
    }

    @Test
    void seatUpdateOnlyChangesNumberAndFlagsUnderParentAndStatusGuard() throws SQLException {
        when(statement.getUpdateCount()).thenReturn(1);
        context.getBean(SeatMapper.class).update(9L, 3L, new SeatInput("002", true, false));
        assertThat(preparedSql()).isEqualTo("UPDATE d_seat SET seat_no = ?, has_fixed_socket = ?, "
                + "has_track_socket = ? WHERE id = ? AND room_id = ? AND status != 'RETIRED'");
        verify(statement).setString(1, "002");
        verify(statement).setLong(4, 9L);
        verify(statement).setLong(5, 3L);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void openingSearchBindsExactFlagAndWeekday(boolean enabled) throws SQLException {
        columns("id");
        context.getBean(RoomOpeningTimeMapper.class).search(3L, 7, enabled);
        assertThat(preparedSql()).endsWith("FROM d_room_opening_time WHERE room_id = ? AND weekday = ? "
                + "AND is_enabled = ? ORDER BY weekday ASC, open_time ASC, id ASC");
        verify(statement).setLong(1, 3L);
        verify(statement).setInt(2, 7);
        verify(statement).setBoolean(3, enabled);
    }

    @Test
    void unfilteredOpeningSearchIncludesAllSlots() throws SQLException {
        columns("id");
        context.getBean(RoomOpeningTimeMapper.class).search(3L, null, null);
        assertQuery(3L, "FROM d_room_opening_time WHERE room_id = ? ORDER BY weekday ASC, open_time ASC, id ASC");
    }

    @Test
    void deletesOnlyRequestedRoomsWeek() throws SQLException {
        when(statement.getUpdateCount()).thenReturn(3);
        assertThat(context.getBean(RoomOpeningTimeMapper.class).deleteByRoomId(3L)).isEqualTo(3);
        assertThat(preparedSql()).isEqualTo("DELETE FROM d_room_opening_time WHERE room_id = ?");
        verify(statement).setLong(1, 3L);
    }

    @Test
    void insertsTimesWithSecondsAndBothEnabledFlags() throws SQLException {
        when(statement.getUpdateCount()).thenReturn(2);
        var start = LocalTime.of(8, 0, 15);
        var slots = List.of(new OpeningTimeSlotInput(1, start, LocalTime.NOON, false),
                new OpeningTimeSlotInput(7, LocalTime.NOON, LocalTime.of(23, 59, 59), true));
        assertThat(context.getBean(RoomOpeningTimeMapper.class).insertSlots(3L, slots)).isEqualTo(2);
        assertThat(preparedSql()).startsWith("INSERT INTO d_room_opening_time "
                + "(room_id, weekday, open_time, close_time, is_enabled) VALUES");
        verify(statement).setLong(1, 3L);
        verify(statement).setInt(2, 1);
        verify(statement).setObject(3, start);
        verify(statement).setObject(4, LocalTime.NOON);
        verify(statement).setBoolean(5, false);
        verify(statement).setLong(6, 3L);
        verify(statement).setInt(7, 7);
        verify(statement).setBoolean(10, true);
    }

    private String preparedSql() throws SQLException {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(connection).prepareStatement(sql.capture());
        return sql.getValue().replaceAll("\\s+", " ").trim();
    }

    @Test
    void restoringRoomBindsSqlNullAndChecksPreviousStatus() throws SQLException {
        when(statement.getUpdateCount()).thenReturn(1);
        assertThat(context.getBean(RoomMapper.class)
                .updateStatus(3L, ResourceStatus.DISABLED, ResourceStatus.NORMAL, null)).isOne();
        assertThat(preparedSql()).isEqualTo("UPDATE d_room SET status = ?, status_reason = ? "
                + "WHERE id = ? AND status = ? AND status != 'RETIRED'");
        verify(statement).setString(1, "NORMAL");
        verify(statement).setNull(2, Types.VARCHAR);
        verify(statement).setLong(3, 3L);
        verify(statement).setString(4, "DISABLED");
    }

    @Test
    void seatStatusUpdateBindsReasonAndGuardsParentAndPreviousState() throws SQLException {
        when(statement.getUpdateCount()).thenReturn(1);
        assertThat(context.getBean(SeatMapper.class)
                .updateStatus(9L, 3L, ResourceStatus.NORMAL, ResourceStatus.DISABLED, "检修")).isOne();
        assertThat(preparedSql()).isEqualTo("UPDATE d_seat SET status = ?, status_reason = ? "
                + "WHERE id = ? AND room_id = ? AND status = ? AND status != 'RETIRED'");
        verify(statement).setString(1, "DISABLED");
        verify(statement).setString(2, "检修");
        verify(statement).setLong(3, 9L);
        verify(statement).setLong(4, 3L);
        verify(statement).setString(5, "NORMAL");
    }

    private void columns(String... names) throws SQLException {
        ResultSetMetaData metadata = mock(ResultSetMetaData.class);
        when(rows.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(names.length);
        for (int i = 0; i < names.length; i++) {
            when(metadata.getColumnLabel(i + 1)).thenReturn(names[i]);
            when(metadata.getColumnType(i + 1)).thenReturn(Types.OTHER);
        }
    }

    private void assertQuery(long id, String suffix) throws SQLException {
        verify(statement).setLong(1, id);
        assertThat(preparedSql()).startsWith("SELECT ").endsWith(suffix);
    }
}
