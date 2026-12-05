package com.example.orderflow.application.availability;

import java.time.LocalTime;
import java.util.List;

public record UpdateOperatingConfigurationCommand(
        int expectedVersion,
        String timezone,
        int cancellationCutoffMinutes,
        int slotDurationMinutes,
        int minimumLeadTimeMinutes,
        int slotCapacity,
        List<WeeklyHours> weeklyHours) {
    public UpdateOperatingConfigurationCommand {
        weeklyHours = List.copyOf(weeklyHours);
    }

    public record WeeklyHours(int weekday, LocalTime opensAt, LocalTime closesAt) {
    }
}
