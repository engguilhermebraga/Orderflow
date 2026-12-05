package com.example.orderflow.application.order;

import java.time.Instant;
import java.util.UUID;

public interface OrderReservationPort {
    UUID reserveCapacity(
            UUID companyId,
            UUID configurationId,
            Instant startsAt,
            Instant endsAt,
            int capacity);
}
