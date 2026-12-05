package com.example.orderflow.api.order;

import com.example.orderflow.application.order.OrderCommandService;
import com.example.orderflow.application.order.CreateScheduledOrderCommand;
import com.example.orderflow.application.order.CreateScheduledOrderService;
import com.example.orderflow.application.order.OrderPageResponse;
import com.example.orderflow.application.order.OrderQueryService;
import com.example.orderflow.application.order.OrderResponse;
import com.example.orderflow.application.order.TransitionOrderRequest;
import com.example.orderflow.domain.order.OrderItemQuantity;
import com.example.orderflow.domain.order.OrderStatus;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {
    private final OrderQueryService queryService;
    private final OrderCommandService commandService;
    private final CreateScheduledOrderService createScheduledOrderService;

    public OrderController(
            OrderQueryService queryService,
            OrderCommandService commandService,
            CreateScheduledOrderService createScheduledOrderService) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.createScheduledOrderService = createScheduledOrderService;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        CreateScheduledOrderCommand command = new CreateScheduledOrderCommand(
                request.scheduledStartAt(),
                request.items().stream()
                        .map(item -> new OrderItemQuantity(item.productId(), item.quantity()))
                        .toList());
        OrderResponse response = createScheduledOrderService.create(command);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Location", "/api/v1/orders/" + response.id())
                .body(response);
    }

    @GetMapping("/{orderId}")
    public OrderResponse get(@PathVariable UUID orderId) {
        return queryService.get(orderId);
    }

    @GetMapping
    public OrderPageResponse list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return queryService.list(page, size, status, from, to);
    }

    @PostMapping("/{orderId}/transitions")
    public OrderResponse transition(
            @PathVariable UUID orderId,
            @Valid @RequestBody TransitionOrderRequest request) {
        return commandService.transition(orderId, request);
    }
}
