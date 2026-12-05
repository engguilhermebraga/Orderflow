package com.example.orderflow.application.availability;

import com.example.orderflow.domain.availability.OperatingHours;

import java.util.List;
import java.util.UUID;

public record OperatingConfiguration(
        UUID id,
        UUID companyId,
        int version,
        String timezone,
        Integer cancellationCutoffMinutes,
        Integer slotDurationMinutes,
        Integer minimumLeadTimeMinutes,
        Integer slotCapacity,
        List<OperatingHours> weeklyHours) {
    public OperatingConfiguration {
        weeklyHours = List.copyOf(weeklyHours);
    }
}
