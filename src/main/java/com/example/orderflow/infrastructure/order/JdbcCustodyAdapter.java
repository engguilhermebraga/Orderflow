package com.example.orderflow.infrastructure.order;

import com.example.orderflow.application.order.CustodyPort;
import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class JdbcCustodyAdapter implements CustodyPort {
    private final NamedParameterJdbcTemplate jdbc;

    public JdbcCustodyAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void requestRelease(Order order, OrderActor actor) {
        recordIntent(order, actor, "RELEASE_REQUESTED");
    }

    @Override
    public void requestRefund(Order order, OrderActor actor) {
        recordIntent(order, actor, "REFUND_REQUESTED");
    }

    private void recordIntent(Order order, OrderActor actor, String action) {
        Integer existing = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM custody_action
                WHERE company_id = :companyId AND order_id = :orderId AND action = :action
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", order.companyId())
                        .addValue("orderId", order.id())
                        .addValue("action", action),
                Integer.class);
        if (existing != null && existing > 0) {
            return;
        }
        jdbc.update(
                """
                INSERT INTO custody_action (
                    id, company_id, order_id, actor_user_id, actor_role, action,
                    status, idempotency_key
                ) VALUES (
                    :id, :companyId, :orderId, :actorUserId, :actorRole, :action,
                    'PENDING', :idempotencyKey
                )
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("companyId", order.companyId())
                        .addValue("orderId", order.id())
                        .addValue("actorUserId", actor.userId())
                        .addValue("actorRole", actor.role().name())
                        .addValue("action", action)
                        .addValue("idempotencyKey", order.id() + ":" + action));
    }
}
