package com.example.orderflow.domain.availability;

import java.time.Instant;

public record AvailableSlot(
        Instant startsAt,
        Instant endsAt,
        int capacity,
        int availableCapacity) {
}
