package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.OrderItemQuantity;

import java.time.Instant;
import java.util.List;

public record CreateScheduledOrderCommand(
        Instant scheduledStartAt,
        List<OrderItemQuantity> items) {
    public CreateScheduledOrderCommand {
        items = List.copyOf(items);
    }
}
