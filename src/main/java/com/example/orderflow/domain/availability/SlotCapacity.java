package com.example.orderflow.domain.availability;

import java.time.Instant;
import java.util.Objects;

public record SlotCapacity(Instant startsAt, Instant endsAt, int capacity, int reservedCount) {
    public SlotCapacity {
        Objects.requireNonNull(startsAt);
        Objects.requireNonNull(endsAt);
        if (!endsAt.isAfter(startsAt) || capacity <= 0 || reservedCount < 0) {
            throw new IllegalArgumentException("A capacidade persistida do slot é inválida.");
        }
    }
}
