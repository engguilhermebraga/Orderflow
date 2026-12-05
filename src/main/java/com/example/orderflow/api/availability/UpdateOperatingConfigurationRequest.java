package com.example.orderflow.api.availability;

import com.example.orderflow.application.availability.UpdateOperatingConfigurationCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateOperatingConfigurationRequest(
        @Min(0) int expectedVersion,
        @NotBlank @Size(max = 64) String timezone,
        @Min(0) int cancellationCutoffMinutes,
        @Min(1) int slotDurationMinutes,
        @Min(0) int minimumLeadTimeMinutes,
        @Min(1) int slotCapacity,
        @NotNull List<@Valid WeeklyHoursRequest> weeklyHours) {
    public UpdateOperatingConfigurationCommand toCommand() {
        return new UpdateOperatingConfigurationCommand(
                expectedVersion,
                timezone,
                cancellationCutoffMinutes,
                slotDurationMinutes,
                minimumLeadTimeMinutes,
                slotCapacity,
                weeklyHours.stream()
                        .map(hours -> new UpdateOperatingConfigurationCommand.WeeklyHours(
                                hours.weekday(),
                                hours.opensAt(),
                                hours.closesAt()))
                        .toList());
    }

    public record WeeklyHoursRequest(
            @Min(1) @jakarta.validation.constraints.Max(7) int weekday,
            @NotNull java.time.LocalTime opensAt,
            @NotNull java.time.LocalTime closesAt) {
    }
}
