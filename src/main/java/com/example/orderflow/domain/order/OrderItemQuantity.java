package com.example.orderflow.domain.order;

import java.util.UUID;

public record OrderItemQuantity(UUID productId, int quantity) {
}
