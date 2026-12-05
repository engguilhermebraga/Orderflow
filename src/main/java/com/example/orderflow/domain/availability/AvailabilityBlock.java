package com.example.orderflow.domain.availability;

import java.time.Instant;
import java.util.Objects;

public record AvailabilityBlock(Instant startsAt, Instant endsAt) {
    public AvailabilityBlock {
        Objects.requireNonNull(startsAt);
        Objects.requireNonNull(endsAt);
        if (!endsAt.isAfter(startsAt)) {
            throw new IllegalArgumentException("O fim do bloqueio deve ser posterior ao início.");
        }
    }
}
