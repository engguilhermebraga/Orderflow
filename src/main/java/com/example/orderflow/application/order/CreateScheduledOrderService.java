package com.example.orderflow.application.order;

import com.example.orderflow.application.availability.AvailabilityRepository;
import com.example.orderflow.application.availability.OperatingConfiguration;
import com.example.orderflow.domain.availability.AvailabilityBlock;
import com.example.orderflow.domain.availability.AvailabilityConfigurationIncompleteException;
import com.example.orderflow.domain.availability.AvailabilityCalculator;
import com.example.orderflow.domain.availability.AvailableSlot;
import com.example.orderflow.domain.availability.OperatingConfigurationNotFoundException;
import com.example.orderflow.domain.catalog.CatalogItem;
import com.example.orderflow.domain.order.InvalidScheduledTimeException;
import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.OrderForbiddenException;
import com.example.orderflow.domain.order.OrderItemQuantity;
import com.example.orderflow.domain.order.OrderPricing;
import com.example.orderflow.domain.order.OrderRole;
import com.example.orderflow.domain.order.OrderStatus;
import com.example.orderflow.domain.order.PricedOrder;
import com.example.orderflow.domain.order.PricedOrderLine;
import com.example.orderflow.security.CurrentActorProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class CreateScheduledOrderService {
    private final OrderCatalogRepository catalogRepository;
    private final AvailabilityRepository availabilityRepository;
    private final OrderReservationPort reservationPort;
    private final OrderCreationRepository creationRepository;
    private final CurrentActorProvider currentActorProvider;
    private final AvailabilityCalculator availabilityCalculator;
    private final OrderPricing orderPricing;
    private final Clock clock;

    public CreateScheduledOrderService(
            OrderCatalogRepository catalogRepository,
            AvailabilityRepository availabilityRepository,
            OrderReservationPort reservationPort,
            OrderCreationRepository creationRepository,
            CurrentActorProvider currentActorProvider,
            AvailabilityCalculator availabilityCalculator,
            OrderPricing orderPricing,
            Clock clock) {
        this.catalogRepository = catalogRepository;
        this.availabilityRepository = availabilityRepository;
        this.reservationPort = reservationPort;
        this.creationRepository = creationRepository;
        this.currentActorProvider = currentActorProvider;
        this.availabilityCalculator = availabilityCalculator;
        this.orderPricing = orderPricing;
        this.clock = clock;
    }

    @Transactional
    public OrderResponse create(CreateScheduledOrderCommand command) {
        OrderActor actor = currentActorProvider.currentActor();
        if (actor.role() != OrderRole.CLIENTE) {
            throw new OrderForbiddenException();
        }

        OperatingConfiguration configuration = availabilityRepository
                .findActiveConfiguration(actor.companyId())
                .orElseThrow(OperatingConfigurationNotFoundException::new);
        if (configuration.slotDurationMinutes() == null
                || configuration.minimumLeadTimeMinutes() == null
                || configuration.slotCapacity() == null) {
            throw new AvailabilityConfigurationIncompleteException();
        }

        ZoneId timezone = ZoneId.of(configuration.timezone());
        Instant requestedStart = command.scheduledStartAt();
        ZonedDateTime localStart = requestedStart.atZone(timezone);
        Instant dayStart = localStart.toLocalDate().atStartOfDay(timezone).toInstant();
        Instant dayEnd = localStart.toLocalDate().plusDays(1).atStartOfDay(timezone).toInstant();
        List<AvailabilityBlock> blocks = availabilityRepository.findBlocks(
                actor.companyId(), dayStart, dayEnd);
        List<AvailableSlot> candidates = availabilityCalculator.calculate(
                localStart.toLocalDate(),
                timezone,
                configuration.slotDurationMinutes(),
                configuration.minimumLeadTimeMinutes(),
                configuration.slotCapacity(),
                configuration.weeklyHours(),
                blocks,
                List.of(),
                clock);
        AvailableSlot requestedSlot = candidates.stream()
                .filter(slot -> slot.startsAt().equals(requestedStart))
                .findFirst()
                .orElseThrow(InvalidScheduledTimeException::new);

        List<OrderItemQuantity> quantities = command.items();
        List<UUID> productIds = quantities.stream().map(OrderItemQuantity::productId).distinct().toList();
        List<CatalogItem> catalogItems = catalogRepository.findItems(actor.companyId(), productIds);
        PricedOrder pricedOrder = orderPricing.calculate(actor.companyId(), quantities, catalogItems);

        if (requestedStart.isBefore(Instant.now(clock)
                .plusSeconds(configuration.minimumLeadTimeMinutes() * 60L))) {
            throw new InvalidScheduledTimeException();
        }
        UUID slotId = reservationPort.reserveCapacity(
                actor.companyId(),
                configuration.id(),
                requestedSlot.startsAt(),
                requestedSlot.endsAt(),
                configuration.slotCapacity());
        Instant createdAt = Instant.now(clock);
        UUID orderId = UUID.randomUUID();
        Order order = new Order(
                orderId,
                actor.companyId(),
                actor.userId(),
                slotId,
                "OF-" + orderId,
                OrderStatus.PENDENTE,
                pricedOrder.currency(),
                pricedOrder.subtotal(),
                pricedOrder.total(),
                requestedSlot.startsAt(),
                requestedSlot.endsAt(),
                createdAt,
                createdAt,
                0);

        creationRepository.create(order, pricedOrder.items(), actor, createdAt);
        return OrderResponse.from(order, pricedOrder.items().stream()
                .map(this::toSnapshot)
                .toList());
    }

    private OrderItemSnapshot toSnapshot(PricedOrderLine item) {
        return new OrderItemSnapshot(
                item.productId(),
                item.sku(),
                item.name(),
                item.quantity(),
                item.unitPrice().toPlainString(),
                item.lineTotal().toPlainString());
    }
}
