package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.OrderStatus;
import com.example.orderflow.domain.order.OrderTransitionContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository {
    Page<Order> findOrders(
            OrderActor actor,
            OrderStatus status,
            Instant from,
            Instant to,
            Pageable pageable);

    Optional<OrderTransitionContext> findForTransition(OrderActor actor, UUID orderId);

    boolean updateStatus(Order order, OrderStatus target, Instant updatedAt);
}
