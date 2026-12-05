package com.example.orderflow.application.availability;

import com.example.orderflow.domain.availability.AvailabilityBlockType;

import java.time.LocalDate;
import java.time.LocalTime;

public record CreateAvailabilityBlockCommand(
        LocalDate date,
        AvailabilityBlockType type,
        LocalTime startTime,
        LocalTime endTime,
        String reason) {
}
