package com.example.orderflow.domain.availability;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

public class AvailabilityCalculator {
    public List<AvailableSlot> calculate(
            LocalDate date,
            ZoneId timezone,
            int slotDurationMinutes,
            int minimumLeadTimeMinutes,
            int defaultCapacity,
            List<OperatingHours> weeklyHours,
            List<AvailabilityBlock> blocks,
            List<SlotCapacity> persistedCapacities,
            Clock clock) {
        Objects.requireNonNull(date);
        Objects.requireNonNull(timezone);
        Objects.requireNonNull(weeklyHours);
        Objects.requireNonNull(blocks);
        Objects.requireNonNull(persistedCapacities);
        Objects.requireNonNull(clock);
        if (slotDurationMinutes <= 0 || minimumLeadTimeMinutes < 0 || defaultCapacity <= 0) {
            throw new IllegalArgumentException("A política de disponibilidade é inválida.");
        }

        Instant earliestStart = Instant.now(clock).plusSeconds(minimumLeadTimeMinutes * 60L);
        Map<SlotKey, SlotCapacity> existingSlots = persistedCapacities.stream()
                .collect(Collectors.toMap(
                        slot -> new SlotKey(slot.startsAt(), slot.endsAt()),
                        Function.identity(),
                        (first, ignored) -> first));
        List<AvailableSlot> available = new ArrayList<>();

        weeklyHours.stream()
                .filter(hours -> hours.weekday().equals(date.getDayOfWeek()))
                .sorted(Comparator.comparing(OperatingHours::opensAt))
                .forEach(hours -> {
                    LocalDateTime localStart = date.atTime(hours.opensAt());
                    LocalDateTime localClose = date.atTime(hours.closesAt());
                    while (!localStart.plusMinutes(slotDurationMinutes).isAfter(localClose)) {
                        ZonedDateTime zonedStart = localStart.atZone(timezone);
                        ZonedDateTime zonedEnd = localStart.plusMinutes(slotDurationMinutes).atZone(timezone);
                        Instant startsAt = zonedStart.toInstant();
                        Instant endsAt = zonedEnd.toInstant();
                        if (endsAt.isAfter(startsAt)
                                && !startsAt.isBefore(earliestStart)
                                && blocks.stream().noneMatch(block -> overlaps(startsAt, endsAt, block))) {
                            SlotCapacity persisted = existingSlots.get(new SlotKey(startsAt, endsAt));
                            int capacity = persisted == null ? defaultCapacity : persisted.capacity();
                            int reserved = persisted == null ? 0 : persisted.reservedCount();
                            if (reserved < capacity) {
                                available.add(new AvailableSlot(
                                        startsAt,
                                        endsAt,
                                        capacity,
                                        capacity - reserved));
                            }
                        }
                        localStart = localStart.plusMinutes(slotDurationMinutes);
                    }
                });
        return List.copyOf(available);
    }

    private boolean overlaps(Instant startsAt, Instant endsAt, AvailabilityBlock block) {
        return startsAt.isBefore(block.endsAt()) && endsAt.isAfter(block.startsAt());
    }

    private record SlotKey(Instant startsAt, Instant endsAt) {
    }
}
