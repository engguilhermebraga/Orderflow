package com.example.orderflow.domain.order;

public record OrderTransitionContext(Order order, int cancellationCutoffMinutes) {
}
