package com.campus.d.space.dto;

import java.time.LocalTime;

public record OpeningTimeSlotInput(int weekday, LocalTime openTime, LocalTime closeTime, boolean isEnabled) {
}
