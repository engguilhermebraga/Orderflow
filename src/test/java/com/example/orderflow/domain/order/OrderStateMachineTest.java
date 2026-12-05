package com.example.orderflow.domain.order;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class OrderStateMachineTest {
    private static final Instant NOW = Instant.parse("2030-01-01T10:00:00Z");
    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID CUSTOMER_ID = UUID.randomUUID();
    private final OrderStateMachine stateMachine = new OrderStateMachine();

    @ParameterizedTest
    @MethodSource("validTransitions")
    void acceptsOnlyConfiguredTransitions(
            OrderStatus from, OrderStatus to, OrderRole role, boolean customerOwnsOrder) {
        OrderActor actor = new OrderActor(
                COMPANY_ID,
                customerOwnsOrder ? CUSTOMER_ID : UUID.randomUUID(),
                role);

        assertEquals(
                to,
                stateMachine.transition(
                        order(from),
                        to,
                        actor,
                        NOW,
                        60,
                        to == OrderStatus.CANCELADO ? "Motivo registrado" : null));
    }

    @ParameterizedTest
    @MethodSource("allOperationalTransitions")
    void enforcesEveryOperationalTransitionPair(
            OrderStatus from, OrderStatus to, OrderRole role, boolean allowed) {
        if (allowed) {
            assertEquals(
                    to,
                    stateMachine.transition(
                            order(from),
                            to,
                            actor(role),
                            NOW,
                            60,
                            to == OrderStatus.CANCELADO ? "Motivo" : null));
        } else {
            assertThrows(
                    InvalidOrderTransitionException.class,
                    () -> stateMachine.transition(
                            order(from),
                            to,
                            actor(role),
                            NOW,
                            60,
                            to == OrderStatus.CANCELADO ? "Motivo" : null));
        }
    }

    @Test
    void rejectsOperationalTransitionFromAdmin() {
        assertThrows(
                InvalidOrderTransitionException.class,
                () -> stateMachine.transition(
                        order(OrderStatus.PENDENTE),
                        OrderStatus.CONFIRMADO,
                        actor(OrderRole.ADMIN),
                        NOW,
                        60,
                        null));
    }

    @Test
    void clientCannotTransitionOperationally() {
        assertThrows(
                InvalidOrderTransitionException.class,
                () -> stateMachine.transition(
                        order(OrderStatus.PENDENTE),
                        OrderStatus.CONFIRMADO,
                        actor(OrderRole.CLIENTE),
                        NOW,
                        60,
                        null));
    }

    @Test
    void clientMayCancelStrictlyBeforeConfiguredCutoff() {
        Order order = orderAt(OrderStatus.CONFIRMADO, NOW.plusSeconds(3601));
        assertEquals(
                OrderStatus.CANCELADO,
                stateMachine.transition(
                        order, OrderStatus.CANCELADO, actor(OrderRole.CLIENTE), NOW, 60, "Mudança de planos"));
    }

    @Test
    void clientCannotCancelAtOrAfterConfiguredCutoff() {
        Order order = orderAt(OrderStatus.PENDENTE, NOW.plusSeconds(3600));
        assertThrows(
                CancellationWindowClosedException.class,
                () -> stateMachine.transition(
                        order, OrderStatus.CANCELADO, actor(OrderRole.CLIENTE), NOW, 60, "Mudança de planos"));
    }

    @Test
    void clientCannotCancelAnotherCustomersOrder() {
        assertThrows(
                OrderNotFoundException.class,
                () -> stateMachine.transition(
                        order(OrderStatus.PENDENTE),
                        OrderStatus.CANCELADO,
                        new OrderActor(COMPANY_ID, UUID.randomUUID(), OrderRole.CLIENTE),
                        NOW,
                        60,
                        "Motivo"));
    }

    @Test
    void clientCancellationRequiresReason() {
        assertThrows(
                MissingCancellationReasonException.class,
                () -> stateMachine.transition(
                        orderAt(OrderStatus.PENDENTE, NOW.plusSeconds(7200)),
                        OrderStatus.CANCELADO,
                        actor(OrderRole.CLIENTE),
                        NOW,
                        60,
                        " "));
    }

    @Test
    void clientCancellationFailsClosedWhenPolicyIsMissing() {
        assertThrows(
                CancellationPolicyUnavailableException.class,
                () -> stateMachine.transition(
                        orderAt(OrderStatus.PENDENTE, NOW.plusSeconds(7200)),
                        OrderStatus.CANCELADO,
                        actor(OrderRole.CLIENTE),
                        NOW,
                        -1,
                        "Motivo"));
    }

    static Stream<org.junit.jupiter.params.provider.Arguments> validTransitions() {
        return Stream.of(
                arguments(OrderStatus.PENDENTE, OrderStatus.CONFIRMADO, OrderRole.ATENDENTE, false),
                arguments(OrderStatus.CONFIRMADO, OrderStatus.EM_PREPARACAO, OrderRole.ATENDENTE, false),
                arguments(OrderStatus.EM_PREPARACAO, OrderStatus.CONCLUIDO, OrderRole.ATENDENTE, false),
                arguments(OrderStatus.PENDENTE, OrderStatus.CANCELADO, OrderRole.CLIENTE, true),
                arguments(OrderStatus.CONFIRMADO, OrderStatus.CANCELADO, OrderRole.CLIENTE, true),
                arguments(OrderStatus.PENDENTE, OrderStatus.CANCELADO, OrderRole.ATENDENTE, false),
                arguments(OrderStatus.PENDENTE, OrderStatus.CANCELADO, OrderRole.ADMIN, false),
                arguments(OrderStatus.CONFIRMADO, OrderStatus.CANCELADO, OrderRole.ADMIN, false),
                arguments(OrderStatus.EM_PREPARACAO, OrderStatus.CANCELADO, OrderRole.ATENDENTE, false),
                arguments(OrderStatus.EM_PREPARACAO, OrderStatus.CANCELADO, OrderRole.ADMIN, false));
    }

    static Stream<org.junit.jupiter.params.provider.Arguments> allOperationalTransitions() {
        return Arrays.stream(OrderStatus.values())
                .flatMap(from -> Arrays.stream(OrderStatus.values())
                        .flatMap(to -> Stream.of(OrderRole.ATENDENTE, OrderRole.ADMIN)
                                .map(role -> arguments(from, to, role, allowed(from, to, role)))));
    }

    private static boolean allowed(OrderStatus from, OrderStatus to, OrderRole role) {
        if (to == OrderStatus.CANCELADO && from != OrderStatus.CONCLUIDO && from != OrderStatus.CANCELADO) {
            return true;
        }
        return role == OrderRole.ATENDENTE
                && ((from == OrderStatus.PENDENTE && to == OrderStatus.CONFIRMADO)
                || (from == OrderStatus.CONFIRMADO && to == OrderStatus.EM_PREPARACAO)
                || (from == OrderStatus.EM_PREPARACAO && to == OrderStatus.CONCLUIDO));
    }

    private OrderActor actor(OrderRole role) {
        return new OrderActor(COMPANY_ID, CUSTOMER_ID, role);
    }

    private Order order(OrderStatus status) {
        return orderAt(status, NOW.plusSeconds(7200));
    }

    private Order orderAt(OrderStatus status, Instant startAt) {
        return new Order(
                UUID.randomUUID(),
                COMPANY_ID,
                CUSTOMER_ID,
                UUID.randomUUID(),
                "OF-TEST-1",
                status,
                "BRL",
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                startAt,
                startAt.plusSeconds(1800),
                NOW.minusSeconds(100),
                NOW.minusSeconds(100),
                0);
    }
}
