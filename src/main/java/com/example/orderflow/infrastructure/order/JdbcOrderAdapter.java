package com.example.orderflow.infrastructure.order;

import com.example.orderflow.application.order.OrderHistoryRepository;
import com.example.orderflow.application.order.OrderCreationRepository;
import com.example.orderflow.application.order.OrderDetailRepository;
import com.example.orderflow.application.order.OrderItemSnapshot;
import com.example.orderflow.application.order.OrderItemsRepository;
import com.example.orderflow.application.order.OrderRepository;
import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.OrderForbiddenException;
import com.example.orderflow.domain.order.OrderNotFoundException;
import com.example.orderflow.domain.order.OrderRole;
import com.example.orderflow.domain.order.OrderStatus;
import com.example.orderflow.domain.order.OrderTransitionContext;
import com.example.orderflow.domain.order.PricedOrderLine;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcOrderAdapter
        implements OrderRepository, OrderHistoryRepository, OrderItemsRepository,
        OrderCreationRepository, OrderDetailRepository {
    private static final String ORDER_COLUMNS = """
            o.id, o.company_id, o.customer_user_id, o.availability_slot_id, o.order_number,
            o.status, o.currency, o.subtotal, o.total, s.starts_at AS scheduled_start_at,
            s.ends_at AS scheduled_end_at, o.created_at, o.updated_at, o.version
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcOrderAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Page<Order> findOrders(
            OrderActor actor,
            OrderStatus status,
            Instant from,
            Instant to,
            Pageable pageable) {
        requireActiveMembership(actor);
        StringBuilder where = new StringBuilder(" WHERE o.company_id = :companyId");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("companyId", actor.companyId())
                .addValue("role", actor.role().name())
                .addValue("userId", actor.userId())
                .addValue("limit", pageable.getPageSize())
                .addValue("offset", pageable.getOffset());
        where.append(" AND (:role <> 'CLIENTE' OR o.customer_user_id = :userId)");
        if (status != null) {
            where.append(" AND o.status = :status");
            params.addValue("status", status.name());
        }
        if (from != null) {
            where.append(" AND s.starts_at >= :from AND s.starts_at < :to");
            params.addValue("from", Timestamp.from(from));
            params.addValue("to", Timestamp.from(to));
        }

        Long total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM orders o JOIN availability_slot s "
                        + "ON s.company_id = o.company_id AND s.id = o.availability_slot_id" + where,
                params,
                Long.class);
        List<Order> orders = jdbc.query(
                "SELECT " + ORDER_COLUMNS
                        + " FROM orders o JOIN availability_slot s"
                        + " ON s.company_id = o.company_id AND s.id = o.availability_slot_id"
                        + where
                        + " ORDER BY o.created_at DESC, o.id DESC LIMIT :limit OFFSET :offset",
                params,
                this::mapOrder);
        return new PageImpl<>(orders, pageable, total == null ? 0 : total);
    }

    @Override
    public Optional<OrderTransitionContext> findForTransition(OrderActor actor, UUID orderId) {
        requireActiveMembership(actor);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("companyId", actor.companyId())
                .addValue("orderId", orderId)
                .addValue("role", actor.role().name())
                .addValue("userId", actor.userId());
        List<OrderTransitionContext> results = jdbc.query(
                "SELECT " + ORDER_COLUMNS + ", COALESCE((SELECT c.cancellation_cutoff_minutes "
                        + "FROM operating_configuration c WHERE c.company_id = o.company_id "
                        + "AND c.status = 'ACTIVE'), -1) AS cancellation_cutoff_minutes "
                        + "FROM orders o JOIN availability_slot s "
                        + "ON s.company_id = o.company_id AND s.id = o.availability_slot_id "
                        + "WHERE o.company_id = :companyId AND o.id = :orderId "
                        + "AND (:role <> 'CLIENTE' OR o.customer_user_id = :userId) FOR UPDATE",
                params,
                (rs, rowNum) -> new OrderTransitionContext(
                        mapOrder(rs, rowNum),
                        rs.getInt("cancellation_cutoff_minutes")));
        return results.stream().findFirst();
    }

    @Override
    public Optional<Order> findVisibleOrder(OrderActor actor, UUID orderId) {
        requireActiveMembership(actor);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("companyId", actor.companyId())
                .addValue("orderId", orderId)
                .addValue("role", actor.role().name())
                .addValue("userId", actor.userId());
        List<Order> results = jdbc.query(
                "SELECT " + ORDER_COLUMNS
                        + " FROM orders o JOIN availability_slot s "
                        + "ON s.company_id = o.company_id AND s.id = o.availability_slot_id "
                        + "WHERE o.company_id = :companyId AND o.id = :orderId "
                        + "AND (:role <> 'CLIENTE' OR o.customer_user_id = :userId)",
                params,
                this::mapOrder);
        return results.stream().findFirst();
    }

    @Override
    public void create(Order order, List<PricedOrderLine> items, OrderActor actor, Instant occurredAt) {
        if (actor.role() != OrderRole.CLIENTE
                || !actor.companyId().equals(order.companyId())
                || !actor.userId().equals(order.customerUserId())) {
            throw new OrderForbiddenException();
        }
        requireActiveMembership(actor);
        jdbc.update(
                """
                INSERT INTO orders (
                    id, company_id, customer_user_id, availability_slot_id, order_number,
                    status, currency, subtotal, total, version, created_at, updated_at
                ) VALUES (
                    :id, :companyId, :customerUserId, :slotId, :orderNumber,
                    :status, :currency, :subtotal, :total, :version, :createdAt, :updatedAt
                )
                """,
                new MapSqlParameterSource()
                        .addValue("id", order.id())
                        .addValue("companyId", order.companyId())
                        .addValue("customerUserId", order.customerUserId())
                        .addValue("slotId", order.availabilitySlotId())
                        .addValue("orderNumber", order.orderNumber())
                        .addValue("status", order.status().name())
                        .addValue("currency", order.currency())
                        .addValue("subtotal", order.subtotal())
                        .addValue("total", order.total())
                        .addValue("version", order.version())
                        .addValue("createdAt", Timestamp.from(order.createdAt()))
                        .addValue("updatedAt", Timestamp.from(order.updatedAt())));

        for (int index = 0; index < items.size(); index++) {
            PricedOrderLine item = items.get(index);
            jdbc.update(
                    """
                    INSERT INTO order_item (
                        id, company_id, order_id, product_id, line_number,
                        product_sku_snapshot, product_name_snapshot, quantity, unit_price, line_total
                    ) VALUES (
                        :id, :companyId, :orderId, :productId, :lineNumber,
                        :sku, :name, :quantity, :unitPrice, :lineTotal
                    )
                    """,
                    new MapSqlParameterSource()
                            .addValue("id", UUID.randomUUID())
                            .addValue("companyId", order.companyId())
                            .addValue("orderId", order.id())
                            .addValue("productId", item.productId())
                            .addValue("lineNumber", index + 1)
                            .addValue("sku", item.sku())
                            .addValue("name", item.name())
                            .addValue("quantity", item.quantity())
                            .addValue("unitPrice", item.unitPrice())
                            .addValue("lineTotal", item.lineTotal()));
        }

        jdbc.update(
                """
                INSERT INTO order_history (
                    id, company_id, order_id, actor_user_id, actor_role, action,
                    from_status, to_status, occurred_at
                ) VALUES (
                    :id, :companyId, :orderId, :actorUserId, :actorRole, 'CREATED',
                    NULL, :toStatus, :occurredAt
                )
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("companyId", order.companyId())
                        .addValue("orderId", order.id())
                        .addValue("actorUserId", actor.userId())
                        .addValue("actorRole", actor.role().name())
                        .addValue("toStatus", order.status().name())
                        .addValue("occurredAt", Timestamp.from(occurredAt)));
    }

    @Override
    public boolean updateStatus(Order order, OrderStatus target, Instant updatedAt) {
        int updated = jdbc.update(
                "UPDATE orders SET status = :status, version = version + 1, updated_at = :updatedAt "
                        + "WHERE company_id = :companyId AND id = :id AND version = :version",
                new MapSqlParameterSource()
                        .addValue("status", target.name())
                        .addValue("updatedAt", Timestamp.from(updatedAt))
                        .addValue("companyId", order.companyId())
                        .addValue("id", order.id())
                        .addValue("version", order.version()));
        return updated == 1;
    }

    @Override
    public void append(
            Order order,
            OrderStatus target,
            OrderActor actor,
            String reason,
            Instant occurredAt) {
        jdbc.update(
                """
                INSERT INTO order_history (
                    id, company_id, order_id, actor_user_id, actor_role, action,
                    from_status, to_status, reason, occurred_at
                ) VALUES (
                    :id, :companyId, :orderId, :actorUserId, :actorRole, 'STATUS_CHANGED',
                    :fromStatus, :toStatus, :reason, :occurredAt
                )
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("companyId", order.companyId())
                        .addValue("orderId", order.id())
                        .addValue("actorUserId", actor.userId())
                        .addValue("actorRole", actor.role().name())
                        .addValue("fromStatus", order.status().name())
                        .addValue("toStatus", target.name())
                        .addValue("reason", reason)
                        .addValue("occurredAt", Timestamp.from(occurredAt)));
    }

    @Override
    public Map<UUID, List<OrderItemSnapshot>> findItems(UUID companyId, List<UUID> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<OrderItemSnapshot>> grouped = new HashMap<>();
        jdbc.query(
                """
                SELECT order_id, product_id, product_sku_snapshot, product_name_snapshot,
                       quantity, unit_price, line_total
                FROM order_item
                WHERE company_id = :companyId AND order_id IN (:orderIds)
                ORDER BY order_id, line_number
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", companyId)
                        .addValue("orderIds", orderIds),
                (RowCallbackHandler) rs -> grouped
                        .computeIfAbsent(rs.getObject("order_id", UUID.class), ignored -> new ArrayList<>())
                        .add(new OrderItemSnapshot(
                                rs.getObject("product_id", UUID.class),
                                rs.getString("product_sku_snapshot"),
                                rs.getString("product_name_snapshot"),
                                rs.getInt("quantity"),
                                rs.getBigDecimal("unit_price").toPlainString(),
                                rs.getBigDecimal("line_total").toPlainString())));
        return grouped;
    }

    private void requireActiveMembership(OrderActor actor) {
        Integer memberships = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM company_member
                WHERE company_id = :companyId AND user_id = :userId
                  AND role = :role AND status = 'ACTIVE'
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", actor.companyId())
                        .addValue("userId", actor.userId())
                        .addValue("role", actor.role().name()),
                Integer.class);
        if (memberships == null || memberships == 0) {
            throw new OrderForbiddenException();
        }
    }

    private Order mapOrder(ResultSet rs, int rowNum) throws SQLException {
        return new Order(
                rs.getObject("id", UUID.class),
                rs.getObject("company_id", UUID.class),
                rs.getObject("customer_user_id", UUID.class),
                rs.getObject("availability_slot_id", UUID.class),
                rs.getString("order_number"),
                OrderStatus.valueOf(rs.getString("status")),
                rs.getString("currency"),
                rs.getBigDecimal("subtotal"),
                rs.getBigDecimal("total"),
                rs.getTimestamp("scheduled_start_at").toInstant(),
                rs.getTimestamp("scheduled_end_at").toInstant(),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }
}
