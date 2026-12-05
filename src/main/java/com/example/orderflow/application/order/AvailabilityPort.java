package com.example.orderflow.application.order;

import java.util.UUID;

public interface AvailabilityPort {
    void releaseReservedCapacity(UUID companyId, UUID slotId);
}
