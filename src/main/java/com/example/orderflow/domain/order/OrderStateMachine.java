package com.example.orderflow.domain.order;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public final class OrderStateMachine {
    private static final Map<OrderStatus, Set<OrderStatus>> TRANSITIONS = transitions();

    public OrderStatus transition(
            Order order,
            OrderStatus target,
            OrderActor actor,
            Instant now,
            int cancellationCutoffMinutes,
            String reason) {
        if (!order.companyId().equals(actor.companyId())) {
            throw new OrderNotFoundException();
        }
        if (order.status() == OrderStatus.CANCELADO || order.status() == OrderStatus.CONCLUIDO
                || !TRANSITIONS.get(order.status()).contains(target)) {
            throw new InvalidOrderTransitionException();
        }

        if (target == OrderStatus.CANCELADO) {
            validateCancellation(order, actor, now, cancellationCutoffMinutes, reason);
        } else {
            validateOperationalTransition(order.status(), target, actor.role());
        }
        return target;
    }

    private void validateCancellation(
            Order order, OrderActor actor, Instant now, int cutoffMinutes, String reason) {
        if (actor.role() == OrderRole.CLIENTE) {
            if (!order.customerUserId().equals(actor.userId())) {
                throw new OrderNotFoundException();
            }
        }
        if (reason == null || reason.isBlank()) {
            throw new MissingCancellationReasonException();
        }
        if (actor.role() == OrderRole.CLIENTE) {
            if (cutoffMinutes < 0) {
                throw new CancellationPolicyUnavailableException();
            }
            if (order.status() == OrderStatus.EM_PREPARACAO) {
                throw new InvalidOrderTransitionException();
            }
            Instant cutoff = order.scheduledStartAt().minus(Duration.ofMinutes(cutoffMinutes));
            if (!now.isBefore(cutoff)) {
                throw new CancellationWindowClosedException();
            }
            return;
        }
        if (actor.role() != OrderRole.ATENDENTE && actor.role() != OrderRole.ADMIN) {
            throw new InvalidOrderTransitionException();
        }
    }

    private void validateOperationalTransition(OrderStatus from, OrderStatus to, OrderRole role) {
        if (role == OrderRole.ATENDENTE
                && ((from == OrderStatus.PENDENTE && to == OrderStatus.CONFIRMADO)
                || (from == OrderStatus.CONFIRMADO && to == OrderStatus.EM_PREPARACAO)
                || (from == OrderStatus.EM_PREPARACAO && to == OrderStatus.CONCLUIDO))) {
            return;
        }
        throw new InvalidOrderTransitionException();
    }

    private static Map<OrderStatus, Set<OrderStatus>> transitions() {
        Map<OrderStatus, Set<OrderStatus>> transitions = new EnumMap<>(OrderStatus.class);
        transitions.put(OrderStatus.PENDENTE, EnumSet.of(OrderStatus.CONFIRMADO, OrderStatus.CANCELADO));
        transitions.put(OrderStatus.CONFIRMADO, EnumSet.of(OrderStatus.EM_PREPARACAO, OrderStatus.CANCELADO));
        transitions.put(OrderStatus.EM_PREPARACAO, EnumSet.of(OrderStatus.CONCLUIDO, OrderStatus.CANCELADO));
        transitions.put(OrderStatus.CONCLUIDO, EnumSet.noneOf(OrderStatus.class));
        transitions.put(OrderStatus.CANCELADO, EnumSet.noneOf(OrderStatus.class));
        return Map.copyOf(transitions);
    }
}
