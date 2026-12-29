package com.campus.m2;

import com.campus.common.exception.ApiException;
import com.campus.d.space.dto.OpeningTimeDTO;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClassroomSlotTest {
    private OpeningTimeDTO window(int start, int end) {
        return new OpeningTimeDTO(1L, 1L, 1, LocalTime.of(start, 0), LocalTime.of(end, 0), true, null, null);
    }

    @Test
    void mergesAdjacentWindowsButRejectsGapsAndPartialHours() {
        var start = LocalDateTime.of(2030, 1, 7, 9, 0);
        var slot = new ClassroomAvailability.Slot(start, start.plusHours(3));
        assertTrue(slot.covered(List.of(window(10, 12), window(8, 10))));
        assertFalse(slot.covered(List.of(window(8, 10), window(11, 12))));
        assertThrows(ApiException.class, () -> new ClassroomAvailability.Slot(start, start.plusMinutes(45)));
    }
}
