package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.OrderStatus;

import java.time.Instant;

public interface OrderHistoryRepository {
    void append(
            Order order,
            OrderStatus target,
            OrderActor actor,
            String reason,
            Instant occurredAt);
}
