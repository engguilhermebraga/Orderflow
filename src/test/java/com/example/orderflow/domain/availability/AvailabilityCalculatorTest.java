package com.example.orderflow.domain.availability;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AvailabilityCalculatorTest {
    private static final ZoneId UTC = ZoneOffset.UTC;
    private static final Instant NOW = Instant.parse("2030-01-07T08:00:00Z");
    private final AvailabilityCalculator calculator = new AvailabilityCalculator();
    private final Clock clock = Clock.fixed(NOW, UTC);

    @Test
    void closedWeekdayHasNoAvailableSlots() {
        List<AvailableSlot> slots = calculate(
                LocalDate.parse("2030-01-07"),
                List.of(hours(DayOfWeek.TUESDAY, "09:00", "12:00")),
                List.of(),
                List.of());

        assertEquals(List.of(), slots);
    }

    @Test
    void pastDateHasNoAvailableSlots() {
        List<AvailableSlot> slots = calculate(
                LocalDate.parse("2030-01-06"),
                List.of(hours(DayOfWeek.SUNDAY, "09:00", "12:00")),
                List.of(),
                List.of());

        assertEquals(List.of(), slots);
    }

    @Test
    void omitsSlotsThatDoNotMeetMinimumLeadTime() {
        List<AvailableSlot> slots = calculator.calculate(
                LocalDate.parse("2030-01-07"),
                UTC,
                60,
                180,
                5,
                List.of(hours(DayOfWeek.MONDAY, "09:00", "12:00")),
                List.of(),
                List.of(),
                clock);

        assertEquals(1, slots.size());
        assertEquals(Instant.parse("2030-01-07T11:00:00Z"), slots.getFirst().startsAt());
    }

    @Test
    void partialBlockRemovesEverySlotThatOverlapsIt() {
        Instant blockStart = Instant.parse("2030-01-07T09:30:00Z");
        AvailabilityBlock block = new AvailabilityBlock(
                blockStart,
                Instant.parse("2030-01-07T10:30:00Z"));

        List<AvailableSlot> slots = calculate(
                LocalDate.parse("2030-01-07"),
                List.of(hours(DayOfWeek.MONDAY, "09:00", "12:00")),
                List.of(block),
                List.of());

        assertEquals(1, slots.size());
        assertEquals(Instant.parse("2030-01-07T11:00:00Z"), slots.getFirst().startsAt());
    }

    @Test
    void returnsRemainingCapacityAndOmitsFullSlots() {
        Instant firstSlotStart = Instant.parse("2030-01-07T09:00:00Z");
        Instant secondSlotStart = Instant.parse("2030-01-07T10:00:00Z");
        List<SlotCapacity> occupancy = List.of(
                new SlotCapacity(firstSlotStart, firstSlotStart.plusSeconds(3600), 5, 2),
                new SlotCapacity(secondSlotStart, secondSlotStart.plusSeconds(3600), 5, 5));

        List<AvailableSlot> slots = calculate(
                LocalDate.parse("2030-01-07"),
                List.of(hours(DayOfWeek.MONDAY, "09:00", "11:00")),
                List.of(),
                occupancy);

        assertEquals(1, slots.size());
        assertEquals(3, slots.getFirst().availableCapacity());
    }

    private List<AvailableSlot> calculate(
            LocalDate date,
            List<OperatingHours> hours,
            List<AvailabilityBlock> blocks,
            List<SlotCapacity> occupancy) {
        return calculator.calculate(date, UTC, 60, 0, 5, hours, blocks, occupancy, clock);
    }

    private OperatingHours hours(DayOfWeek weekday, String opensAt, String closesAt) {
        return new OperatingHours(
                weekday,
                LocalTime.parse(opensAt),
                LocalTime.parse(closesAt));
    }
}
