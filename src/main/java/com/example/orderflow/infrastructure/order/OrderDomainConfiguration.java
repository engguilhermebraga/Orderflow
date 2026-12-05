package com.example.orderflow.infrastructure.order;

import com.example.orderflow.domain.availability.AvailabilityCalculator;
import com.example.orderflow.domain.order.OrderPricing;
import com.example.orderflow.domain.order.OrderStateMachine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class OrderDomainConfiguration {
    @Bean
    OrderStateMachine orderStateMachine() {
        return new OrderStateMachine();
    }

    @Bean
    AvailabilityCalculator availabilityCalculator() {
        return new AvailabilityCalculator();
    }

    @Bean
    OrderPricing orderPricing() {
        return new OrderPricing();
    }

    @Bean
    Clock applicationClock() {
        return Clock.systemUTC();
    }
}
