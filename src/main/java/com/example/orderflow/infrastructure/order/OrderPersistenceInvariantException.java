package com.example.orderflow.infrastructure.order;

public class OrderPersistenceInvariantException extends RuntimeException {
    public OrderPersistenceInvariantException(String message) {
        super(message);
    }
}
