package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        String orderNumber,
        OrderStatus status,
        Instant scheduledStartAt,
        Instant scheduledEndAt,
        String currency,
        String subtotal,
        String total,
        List<OrderItemSnapshot> items,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static OrderResponse from(Order order, List<OrderItemSnapshot> items) {
        return new OrderResponse(
                order.id(),
                order.orderNumber(),
                order.status(),
                order.scheduledStartAt(),
                order.scheduledEndAt(),
                order.currency(),
                order.subtotal().toPlainString(),
                order.total().toPlainString(),
                items,
                order.version(),
                order.createdAt(),
                order.updatedAt());
    }
}
