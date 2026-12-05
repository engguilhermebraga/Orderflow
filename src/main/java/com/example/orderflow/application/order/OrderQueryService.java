package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.OrderStatus;
import com.example.orderflow.security.CurrentActorProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderQueryService {
    private final OrderRepository orderRepository;
    private final OrderItemsRepository orderItemsRepository;
    private final OrderDetailRepository orderDetailRepository;
    private final CurrentActorProvider currentActorProvider;

    public OrderQueryService(
            OrderRepository orderRepository,
            OrderItemsRepository orderItemsRepository,
            OrderDetailRepository orderDetailRepository,
            CurrentActorProvider currentActorProvider) {
        this.orderRepository = orderRepository;
        this.orderItemsRepository = orderItemsRepository;
        this.orderDetailRepository = orderDetailRepository;
        this.currentActorProvider = currentActorProvider;
    }

    @Transactional(readOnly = true)
    public OrderPageResponse list(
            int page, int size, OrderStatus status, Instant from, Instant to) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Parâmetros de paginação inválidos.");
        }
        if ((from == null) != (to == null) || (from != null && !from.isBefore(to))) {
            throw new IllegalArgumentException("O período deve conter início e fim válidos.");
        }

        OrderActor actor = currentActorProvider.currentActor();
        Page<Order> result = orderRepository.findOrders(
                actor, status, from, to, PageRequest.of(page, size));
        List<UUID> orderIds = result.getContent().stream().map(Order::id).toList();
        Map<UUID, List<OrderItemSnapshot>> items = orderItemsRepository.findItems(actor.companyId(), orderIds);
        List<OrderResponse> responses = result.getContent().stream()
                .map(order -> OrderResponse.from(order, items.getOrDefault(order.id(), List.of())))
                .toList();

        return new OrderPageResponse(
                responses,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID orderId) {
        var actor = currentActorProvider.currentActor();
        Order order = orderDetailRepository.findVisibleOrder(actor, orderId)
                .orElseThrow(com.example.orderflow.domain.order.OrderNotFoundException::new);
        Map<UUID, List<OrderItemSnapshot>> items =
                orderItemsRepository.findItems(actor.companyId(), List.of(orderId));
        return OrderResponse.from(order, items.getOrDefault(orderId, List.of()));
    }
}
