package com.example.orderflow.security;

import com.example.orderflow.domain.order.OrderRole;

import java.util.UUID;
import java.util.Objects;

public record OrderflowPrincipal(UUID companyId, UUID userId, OrderRole role) {
    public OrderflowPrincipal {
        Objects.requireNonNull(companyId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(role);
    }
}
