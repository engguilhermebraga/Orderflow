package com.example.orderflow.domain.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Order(
        UUID id,
        UUID companyId,
        UUID customerUserId,
        UUID availabilitySlotId,
        String orderNumber,
        OrderStatus status,
        String currency,
        BigDecimal subtotal,
        BigDecimal total,
        Instant scheduledStartAt,
        Instant scheduledEndAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
