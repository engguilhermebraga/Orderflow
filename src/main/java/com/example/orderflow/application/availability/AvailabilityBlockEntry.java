package com.example.orderflow.application.availability;

import com.example.orderflow.domain.availability.AvailabilityBlockType;

import java.time.Instant;
import java.util.UUID;

public record AvailabilityBlockEntry(
        UUID id,
        AvailabilityBlockType type,
        Instant startsAt,
        Instant endsAt,
        String reason) {
}
