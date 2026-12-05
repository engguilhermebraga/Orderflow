package com.example.orderflow.domain.availability;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Objects;

public record OperatingHours(DayOfWeek weekday, LocalTime opensAt, LocalTime closesAt) {
    public OperatingHours {
        Objects.requireNonNull(weekday);
        Objects.requireNonNull(opensAt);
        Objects.requireNonNull(closesAt);
        if (!closesAt.isAfter(opensAt)) {
            throw new IllegalArgumentException("O encerramento deve ocorrer após a abertura.");
        }
    }
}
