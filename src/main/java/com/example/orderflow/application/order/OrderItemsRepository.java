package com.example.orderflow.application.order;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface OrderItemsRepository {
    Map<UUID, List<OrderItemSnapshot>> findItems(UUID companyId, List<UUID> orderIds);
}
