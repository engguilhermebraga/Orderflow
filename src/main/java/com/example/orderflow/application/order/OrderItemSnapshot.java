package com.example.orderflow.application.order;

import java.util.UUID;

public record OrderItemSnapshot(
        UUID productId,
        String sku,
        String name,
        int quantity,
        String unitPrice,
        String lineTotal) {
}
