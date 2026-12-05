package com.example.orderflow.application.availability;

import java.time.Instant;

public record AvailabilitySlotResponse(
        Instant startsAt,
        Instant endsAt,
        int capacity,
        int availableCapacity) {
}
