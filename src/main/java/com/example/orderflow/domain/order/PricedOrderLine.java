package com.example.orderflow.domain.order;

import java.math.BigDecimal;
import java.util.UUID;

public record PricedOrderLine(
        UUID productId,
        String sku,
        String name,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal) {
}
