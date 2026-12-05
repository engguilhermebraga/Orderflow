package com.example.orderflow.domain.order;

import java.util.UUID;

public record OrderActor(UUID companyId, UUID userId, OrderRole role) {
}
