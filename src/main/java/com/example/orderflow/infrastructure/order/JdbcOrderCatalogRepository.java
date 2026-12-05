package com.example.orderflow.infrastructure.order;

import com.example.orderflow.application.order.OrderCatalogRepository;
import com.example.orderflow.domain.catalog.CatalogItem;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class JdbcOrderCatalogRepository implements OrderCatalogRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public JdbcOrderCatalogRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<CatalogItem> findItems(UUID companyId, List<UUID> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                """
                SELECT id, company_id, sku, name, unit_price, currency, active
                FROM product
                WHERE company_id = :companyId AND id IN (:productIds)
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", companyId)
                        .addValue("productIds", productIds),
                (rs, rowNum) -> new CatalogItem(
                        rs.getObject("id", UUID.class),
                        rs.getObject("company_id", UUID.class),
                        rs.getString("sku"),
                        rs.getString("name"),
                        rs.getBigDecimal("unit_price"),
                        rs.getString("currency").trim(),
                        rs.getBoolean("active")));
    }
}
