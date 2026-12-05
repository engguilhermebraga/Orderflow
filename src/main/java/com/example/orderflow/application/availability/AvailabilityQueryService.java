package com.example.orderflow.application.availability;

import com.example.orderflow.domain.availability.AvailabilityCalculator;
import com.example.orderflow.domain.availability.AvailabilityConfigurationIncompleteException;
import com.example.orderflow.domain.availability.AvailableSlot;
import com.example.orderflow.security.CurrentActorProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

@Service
public class AvailabilityQueryService {
    private final AvailabilityRepository repository;
    private final CurrentActorProvider currentActorProvider;
    private final AvailabilityCalculator calculator;
    private final Clock clock;

    public AvailabilityQueryService(
            AvailabilityRepository repository,
            CurrentActorProvider currentActorProvider,
            AvailabilityCalculator calculator,
            Clock clock) {
        this.repository = repository;
        this.currentActorProvider = currentActorProvider;
        this.calculator = calculator;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AvailabilityResponse findAvailability(LocalDate date) {
        var actor = currentActorProvider.currentActor();
        OperatingConfiguration configuration = repository.findActiveConfiguration(actor.companyId())
                .orElseThrow(com.example.orderflow.domain.availability.OperatingConfigurationNotFoundException::new);
        if (configuration.slotDurationMinutes() == null
                || configuration.minimumLeadTimeMinutes() == null
                || configuration.slotCapacity() == null) {
            throw new AvailabilityConfigurationIncompleteException();
        }

        ZoneId timezone = ZoneId.of(configuration.timezone());
        ZonedDateTime dayStart = date.atStartOfDay(timezone);
        ZonedDateTime dayEnd = date.plusDays(1).atStartOfDay(timezone);
        List<AvailableSlot> slots = calculator.calculate(
                date,
                timezone,
                configuration.slotDurationMinutes(),
                configuration.minimumLeadTimeMinutes(),
                configuration.slotCapacity(),
                configuration.weeklyHours(),
                repository.findBlocks(actor.companyId(), dayStart.toInstant(), dayEnd.toInstant()),
                repository.findSlotCapacities(actor.companyId(), dayStart.toInstant(), dayEnd.toInstant()),
                clock);
        return new AvailabilityResponse(
                date,
                configuration.timezone(),
                slots.stream()
                        .map(slot -> new AvailabilitySlotResponse(
                                slot.startsAt(),
                                slot.endsAt(),
                                slot.capacity(),
                                slot.availableCapacity()))
                        .toList());
    }
}
