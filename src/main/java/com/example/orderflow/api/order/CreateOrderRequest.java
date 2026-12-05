package com.example.orderflow.api.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public record CreateOrderRequest(
        @NotNull Instant scheduledStartAt,
        @NotEmpty @Size(max = 50) List<@NotNull @Valid CreateOrderItemRequest> items) {
}
