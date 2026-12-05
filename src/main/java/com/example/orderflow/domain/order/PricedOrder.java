package com.example.orderflow.domain.order;

import java.math.BigDecimal;
import java.util.List;

public record PricedOrder(
        String currency,
        BigDecimal subtotal,
        BigDecimal total,
        List<PricedOrderLine> items) {
    public PricedOrder {
        items = List.copyOf(items);
    }
}
