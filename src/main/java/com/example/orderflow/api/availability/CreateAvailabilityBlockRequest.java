package com.example.orderflow.api.availability;

import com.example.orderflow.application.availability.CreateAvailabilityBlockCommand;
import com.example.orderflow.domain.availability.AvailabilityBlockType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;

public record CreateAvailabilityBlockRequest(
        @NotNull LocalDate date,
        @NotNull AvailabilityBlockType type,
        LocalTime startTime,
        LocalTime endTime,
        @NotBlank @Size(max = 500) String reason) {
    public CreateAvailabilityBlockCommand toCommand() {
        return new CreateAvailabilityBlockCommand(date, type, startTime, endTime, reason);
    }

    @AssertTrue(message = "Informe ambos horários locais ou nenhum para bloquear o dia inteiro.")
    public boolean isValidTimeRange() {
        return (startTime == null && endTime == null)
                || (startTime != null && endTime != null && endTime.isAfter(startTime));
    }
}
