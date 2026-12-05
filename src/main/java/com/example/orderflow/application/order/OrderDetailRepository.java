package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;

import java.util.Optional;
import java.util.UUID;

public interface OrderDetailRepository {
    Optional<Order> findVisibleOrder(OrderActor actor, UUID orderId);
}
