package com.example.orderflow.application.availability;

import com.example.orderflow.domain.availability.AvailabilityBlockType;
import com.example.orderflow.domain.availability.OperatingConfigurationNotFoundException;
import com.example.orderflow.domain.availability.OperatingHours;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.OrderForbiddenException;
import com.example.orderflow.domain.order.OrderRole;
import com.example.orderflow.security.CurrentActorProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class OperatingConfigurationService {
    private final AvailabilityRepository repository;
    private final CurrentActorProvider currentActorProvider;

    public OperatingConfigurationService(
            AvailabilityRepository repository,
            CurrentActorProvider currentActorProvider) {
        this.repository = repository;
        this.currentActorProvider = currentActorProvider;
    }

    @Transactional(readOnly = true)
    public OperatingConfigurationResponse getConfiguration() {
        OrderActor actor = requireAdmin();
        OperatingConfiguration configuration = repository.findActiveConfiguration(actor.companyId())
                .orElseThrow(OperatingConfigurationNotFoundException::new);
        return response(configuration);
    }

    @Transactional
    public OperatingConfigurationResponse updateConfiguration(UpdateOperatingConfigurationCommand request) {
        OrderActor actor = requireAdmin();
        ZoneId timezone = parseTimezone(request.timezone());
        List<OperatingHours> weeklyHours = request.weeklyHours().stream()
                .map(hours -> new OperatingHours(
                        DayOfWeek.of(hours.weekday()),
                        hours.opensAt(),
                        hours.closesAt()))
                .toList();
        validateNonOverlappingHours(weeklyHours);
        OperatingConfiguration configuration = repository.saveConfiguration(
                actor.companyId(),
                actor.userId(),
                request.expectedVersion(),
                timezone.getId(),
                request.cancellationCutoffMinutes(),
                request.slotDurationMinutes(),
                request.minimumLeadTimeMinutes(),
                request.slotCapacity(),
                weeklyHours);
        return response(configuration);
    }

    @Transactional
    public AvailabilityBlockResponse createBlock(CreateAvailabilityBlockCommand request) {
        OrderActor actor = requireAdmin();
        OperatingConfiguration configuration = repository.findActiveConfiguration(actor.companyId())
                .orElseThrow(OperatingConfigurationNotFoundException::new);
        ZoneId timezone = parseTimezone(configuration.timezone());
        Instant startsAt;
        Instant endsAt;
        if (request.startTime() == null && request.endTime() == null) {
            startsAt = request.date().atStartOfDay(timezone).toInstant();
            endsAt = request.date().plusDays(1).atStartOfDay(timezone).toInstant();
        } else {
            if (request.startTime() == null || request.endTime() == null
                    || !request.endTime().isAfter(request.startTime())) {
                throw new IllegalArgumentException("Informe um intervalo local válido para o bloqueio.");
            }
            startsAt = request.date().atTime(request.startTime()).atZone(timezone).toInstant();
            endsAt = request.date().atTime(request.endTime()).atZone(timezone).toInstant();
        }
        return AvailabilityBlockResponse.from(repository.createBlock(
                actor.companyId(),
                actor.userId(),
                request.type(),
                startsAt,
                endsAt,
                request.reason().trim()));
    }

    private OrderActor requireAdmin() {
        OrderActor actor = currentActorProvider.currentActor();
        if (actor.role() != OrderRole.ADMIN) {
            throw new OrderForbiddenException();
        }
        return actor;
    }

    private ZoneId parseTimezone(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("O fuso horário deve ser um identificador IANA válido.", exception);
        }
    }

    private void validateNonOverlappingHours(List<OperatingHours> weeklyHours) {
        Map<DayOfWeek, List<OperatingHours>> grouped = new EnumMap<>(DayOfWeek.class);
        weeklyHours.forEach(hours ->
                grouped.computeIfAbsent(hours.weekday(), ignored -> new ArrayList<>()).add(hours));
        grouped.values().forEach(hoursForDay -> {
            hoursForDay.sort(Comparator.comparing(OperatingHours::opensAt));
            LocalTime previousClose = null;
            for (OperatingHours hours : hoursForDay) {
                if (previousClose != null && hours.opensAt().isBefore(previousClose)) {
                    throw new IllegalArgumentException("Os intervalos de funcionamento não podem se sobrepor.");
                }
                previousClose = hours.closesAt();
            }
        });
    }

    private OperatingConfigurationResponse response(OperatingConfiguration configuration) {
        return new OperatingConfigurationResponse(
                configuration.version(),
                configuration.timezone(),
                configuration.cancellationCutoffMinutes(),
                configuration.slotDurationMinutes(),
                configuration.minimumLeadTimeMinutes(),
                configuration.slotCapacity(),
                configuration.weeklyHours().stream()
                        .sorted(Comparator.comparing(OperatingHours::weekday)
                                .thenComparing(OperatingHours::opensAt))
                        .map(hours -> new OperatingConfigurationResponse.WeeklyHoursResponse(
                                hours.weekday().getValue(),
                                hours.opensAt(),
                                hours.closesAt()))
                        .toList());
    }
}
