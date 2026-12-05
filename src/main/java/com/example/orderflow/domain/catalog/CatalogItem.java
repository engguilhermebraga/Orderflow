package com.example.orderflow.domain.catalog;

import java.math.BigDecimal;
import java.util.UUID;

public record CatalogItem(
        UUID id,
        UUID companyId,
        String sku,
        String name,
        BigDecimal unitPrice,
        String currency,
        boolean active) {
}
