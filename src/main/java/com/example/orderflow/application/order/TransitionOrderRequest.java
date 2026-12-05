package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.OrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TransitionOrderRequest(
        @NotNull OrderStatus targetStatus,
        @Size(max = 500) String reason,
        @NotNull Long expectedVersion) {
}
