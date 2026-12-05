package com.example.orderflow.application.availability;

import java.time.LocalTime;
import java.util.List;

public record OperatingConfigurationResponse(
        int version,
        String timezone,
        Integer cancellationCutoffMinutes,
        Integer slotDurationMinutes,
        Integer minimumLeadTimeMinutes,
        Integer slotCapacity,
        List<WeeklyHoursResponse> weeklyHours) {
    public OperatingConfigurationResponse {
        weeklyHours = List.copyOf(weeklyHours);
    }

    public record WeeklyHoursResponse(int weekday, LocalTime opensAt, LocalTime closesAt) {
    }
}
