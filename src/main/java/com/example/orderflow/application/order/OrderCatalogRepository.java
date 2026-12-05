package com.example.orderflow.application.order;

import com.example.orderflow.domain.catalog.CatalogItem;

import java.util.List;
import java.util.UUID;

public interface OrderCatalogRepository {
    List<CatalogItem> findItems(UUID companyId, List<UUID> productIds);
}
