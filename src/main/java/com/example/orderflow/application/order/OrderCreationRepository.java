package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.PricedOrderLine;

import java.time.Instant;
import java.util.List;

public interface OrderCreationRepository {
    void create(Order order, List<PricedOrderLine> items, OrderActor actor, Instant occurredAt);
}
