package com.example.orderflow.security;

import com.example.orderflow.domain.order.OrderActor;

public interface CurrentActorProvider {
    OrderActor currentActor();
}
