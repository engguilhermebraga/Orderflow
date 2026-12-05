package com.example.orderflow.application.availability;

import java.time.LocalDate;
import java.util.List;

public record AvailabilityResponse(
        LocalDate date,
        String timezone,
        List<AvailabilitySlotResponse> slots) {
    public AvailabilityResponse {
        slots = List.copyOf(slots);
    }
}
