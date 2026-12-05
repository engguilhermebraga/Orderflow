package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;

public interface CustodyPort {
    void requestRelease(Order order, OrderActor actor);

    void requestRefund(Order order, OrderActor actor);
}
