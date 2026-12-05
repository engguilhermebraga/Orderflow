package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.OrderNotFoundException;
import com.example.orderflow.domain.order.OrderStateMachine;
import com.example.orderflow.domain.order.OrderStatus;
import com.example.orderflow.domain.order.OrderTransitionContext;
import com.example.orderflow.domain.order.OrderVersionConflictException;
import com.example.orderflow.security.CurrentActorProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderCommandService {
    private final OrderRepository orderRepository;
    private final OrderHistoryRepository historyRepository;
    private final OrderItemsRepository orderItemsRepository;
    private final AvailabilityPort availabilityPort;
    private final CustodyPort custodyPort;
    private final CurrentActorProvider currentActorProvider;
    private final OrderStateMachine stateMachine;
    private final Clock clock;

    public OrderCommandService(
            OrderRepository orderRepository,
            OrderHistoryRepository historyRepository,
            OrderItemsRepository orderItemsRepository,
            AvailabilityPort availabilityPort,
            CustodyPort custodyPort,
            CurrentActorProvider currentActorProvider,
            OrderStateMachine stateMachine,
            Clock clock) {
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
        this.orderItemsRepository = orderItemsRepository;
        this.availabilityPort = availabilityPort;
        this.custodyPort = custodyPort;
        this.currentActorProvider = currentActorProvider;
        this.stateMachine = stateMachine;
        this.clock = clock;
    }

    @Transactional
    public OrderResponse transition(UUID orderId, TransitionOrderRequest request) {
        OrderActor actor = currentActorProvider.currentActor();
        OrderTransitionContext context = orderRepository.findForTransition(actor, orderId)
                .orElseThrow(OrderNotFoundException::new);
        Order order = context.order();

        if (order.version() != request.expectedVersion()) {
            throw new OrderVersionConflictException();
        }

        Instant changedAt = Instant.now(clock);
        OrderStatus target = stateMachine.transition(
                order,
                request.targetStatus(),
                actor,
                changedAt,
                context.cancellationCutoffMinutes(),
                request.reason());
        if (!orderRepository.updateStatus(order, target, changedAt)) {
            throw new OrderVersionConflictException();
        }
        historyRepository.append(order, target, actor, request.reason(), changedAt);

        if (target == OrderStatus.CANCELADO || target == OrderStatus.CONCLUIDO) {
            availabilityPort.releaseReservedCapacity(order.companyId(), order.availabilitySlotId());
        }
        if (target == OrderStatus.CONCLUIDO) {
            custodyPort.requestRelease(order, actor);
        } else if (target == OrderStatus.CANCELADO) {
            custodyPort.requestRefund(order, actor);
        }

        Order updatedOrder = new Order(
                order.id(),
                order.companyId(),
                order.customerUserId(),
                order.availabilitySlotId(),
                order.orderNumber(),
                target,
                order.currency(),
                order.subtotal(),
                order.total(),
                order.scheduledStartAt(),
                order.scheduledEndAt(),
                order.createdAt(),
                changedAt,
                order.version() + 1);
        Map<UUID, List<OrderItemSnapshot>> items =
                orderItemsRepository.findItems(order.companyId(), List.of(orderId));
        return OrderResponse.from(updatedOrder, items.getOrDefault(orderId, List.of()));
    }
}
