package com.example.orderflow.application.availability;

import com.example.orderflow.domain.availability.AvailabilityBlockType;

import java.time.Instant;
import java.util.UUID;

public record AvailabilityBlockResponse(
        UUID id,
        AvailabilityBlockType type,
        Instant startsAt,
        Instant endsAt,
        String reason) {
    public static AvailabilityBlockResponse from(AvailabilityBlockEntry entry) {
        return new AvailabilityBlockResponse(
                entry.id(),
                entry.type(),
                entry.startsAt(),
                entry.endsAt(),
                entry.reason());
    }
}
