package com.example.orderflow.domain.order;

import com.example.orderflow.domain.catalog.CatalogItem;

import java.util.ArrayList;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class OrderPricing {
    public PricedOrder calculate(
            UUID companyId,
            List<OrderItemQuantity> requestedItems,
            List<CatalogItem> catalogItems) {
        if (requestedItems == null || requestedItems.isEmpty()) {
            throw new InvalidOrderItemsException();
        }

        Map<UUID, CatalogItem> catalogById = new HashMap<>();
        for (CatalogItem item : catalogItems) {
            catalogById.put(item.id(), item);
        }

        String currency = null;
        BigDecimal subtotal = BigDecimal.ZERO;
        var pricedItems = new ArrayList<PricedOrderLine>(requestedItems.size());
        for (OrderItemQuantity requestedItem : requestedItems) {
            if (requestedItem.quantity() <= 0) {
                throw new InvalidOrderItemsException();
            }
            CatalogItem item = catalogById.get(requestedItem.productId());
            if (item == null || !item.active() || !item.companyId().equals(companyId)) {
                throw new CatalogItemUnavailableException();
            }
            if (currency != null && !currency.equals(item.currency())) {
                throw new InvalidOrderCurrencyException();
            }
            currency = item.currency();

            BigDecimal lineTotal = item.unitPrice().multiply(BigDecimal.valueOf(requestedItem.quantity()));
            pricedItems.add(new PricedOrderLine(
                    item.id(),
                    item.sku(),
                    item.name(),
                    requestedItem.quantity(),
                    item.unitPrice(),
                    lineTotal));
            subtotal = subtotal.add(lineTotal);
        }

        return new PricedOrder(currency, subtotal, subtotal, pricedItems);
    }
}
