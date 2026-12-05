package com.example.orderflow.domain.order;

import com.example.orderflow.domain.catalog.CatalogItem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrderPricingTest {
    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID PRODUCT_ID = UUID.randomUUID();
    private final OrderPricing pricing = new OrderPricing();

    @Test
    void calculatesTotalsUsingCatalogPrice() {
        CatalogItem product = new CatalogItem(
                PRODUCT_ID, COMPANY_ID, "SKU-1", "Item", new BigDecimal("12.3456"), "BRL", true);

        PricedOrder result = pricing.calculate(
                COMPANY_ID,
                List.of(new OrderItemQuantity(PRODUCT_ID, 2)),
                List.of(product));

        assertEquals(new BigDecimal("24.6912"), result.subtotal());
        assertEquals(new BigDecimal("24.6912"), result.total());
        assertEquals(new BigDecimal("12.3456"), result.items().getFirst().unitPrice());
    }

    @Test
    void rejectsUnavailableCatalogItems() {
        CatalogItem inactiveProduct = new CatalogItem(
                PRODUCT_ID, COMPANY_ID, "SKU-1", "Item", new BigDecimal("10.00"), "BRL", false);

        assertThrows(CatalogItemUnavailableException.class, () -> pricing.calculate(
                COMPANY_ID,
                List.of(new OrderItemQuantity(PRODUCT_ID, 1)),
                List.of(inactiveProduct)));
    }

    @Test
    void rejectsCatalogItemsMissingFromCurrentTenantCatalog() {
        assertThrows(CatalogItemUnavailableException.class, () -> pricing.calculate(
                COMPANY_ID,
                List.of(new OrderItemQuantity(PRODUCT_ID, 1)),
                List.of()));
    }
}
