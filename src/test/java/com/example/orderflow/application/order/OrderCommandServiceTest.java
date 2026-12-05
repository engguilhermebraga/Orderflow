package com.example.orderflow.application.order;

import com.example.orderflow.domain.order.Order;
import com.example.orderflow.domain.order.OrderActor;
import com.example.orderflow.domain.order.OrderRole;
import com.example.orderflow.domain.order.OrderStateMachine;
import com.example.orderflow.domain.order.OrderStatus;
import com.example.orderflow.domain.order.OrderTransitionContext;
import com.example.orderflow.security.CurrentActorProvider;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderCommandServiceTest {
    private static final Instant NOW = Instant.parse("2030-01-01T10:00:00Z");
    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID CUSTOMER_ID = UUID.randomUUID();

    @Test
    void completionReleasesCapacityAndRequestsCustodyRelease() {
        Fixture fixture = new Fixture(OrderStatus.EM_PREPARACAO, OrderRole.ATENDENTE);

        fixture.service.transition(fixture.order.id(), request(OrderStatus.CONCLUIDO));

        assertEquals(1, fixture.availability.releases);
        assertEquals(1, fixture.custody.releases);
        assertEquals(0, fixture.custody.refunds);
        assertEquals(1, fixture.history.entries);
    }

    @Test
    void validCancellationReleasesCapacityAndRequestsRefund() {
        Fixture fixture = new Fixture(OrderStatus.PENDENTE, OrderRole.CLIENTE);

        fixture.service.transition(fixture.order.id(), request(OrderStatus.CANCELADO));

        assertEquals(1, fixture.availability.releases);
        assertEquals(0, fixture.custody.releases);
        assertEquals(1, fixture.custody.refunds);
        assertEquals(1, fixture.history.entries);
    }

    private static TransitionOrderRequest request(OrderStatus status) {
        return new TransitionOrderRequest(
                status,
                status == OrderStatus.CANCELADO ? "Motivo de teste" : null,
                0L);
    }

    private static final class Fixture {
        private final Order order;
        private final FakeAvailability availability = new FakeAvailability();
        private final FakeCustody custody = new FakeCustody();
        private final FakeHistory history = new FakeHistory();
        private final OrderCommandService service;

        private Fixture(OrderStatus status, OrderRole role) {
            UUID startSlot = UUID.randomUUID();
            this.order = new Order(
                    UUID.randomUUID(),
                    COMPANY_ID,
                    CUSTOMER_ID,
                    startSlot,
                    "OF-TEST-1",
                    status,
                    "BRL",
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    NOW.plusSeconds(7200),
                    NOW.plusSeconds(9000),
                    NOW.minusSeconds(100),
                    NOW.minusSeconds(100),
                    0);
            OrderActor actor = new OrderActor(COMPANY_ID, CUSTOMER_ID, role);
            OrderRepository repository = new OrderRepository() {
                @Override
                public Page<Order> findOrders(
                        OrderActor orderActor,
                        OrderStatus orderStatus,
                        Instant from,
                        Instant to,
                        Pageable pageable) {
                    return Page.empty(pageable);
                }

                @Override
                public Optional<OrderTransitionContext> findForTransition(
                        OrderActor orderActor, UUID orderId) {
                    return Optional.of(new OrderTransitionContext(order, 60));
                }

                @Override
                public boolean updateStatus(Order ignored, OrderStatus target, Instant updatedAt) {
                    return true;
                }
            };
            CurrentActorProvider actorProvider = () -> actor;
            service = new OrderCommandService(
                    repository,
                    history,
                    (companyId, orderIds) -> Map.of(),
                    availability,
                    custody,
                    actorProvider,
                    new OrderStateMachine(),
                    Clock.fixed(NOW, java.time.ZoneOffset.UTC));
        }
    }

    private static final class FakeAvailability implements AvailabilityPort {
        private int releases;

        @Override
        public void releaseReservedCapacity(UUID companyId, UUID slotId) {
            releases++;
        }
    }

    private static final class FakeCustody implements CustodyPort {
        private int releases;
        private int refunds;

        @Override
        public void requestRelease(Order order, OrderActor actor) {
            releases++;
        }

        @Override
        public void requestRefund(Order order, OrderActor actor) {
            refunds++;
        }
    }

    private static final class FakeHistory implements OrderHistoryRepository {
        private int entries;

        @Override
        public void append(
                Order order,
                OrderStatus target,
                OrderActor actor,
                String reason,
                Instant occurredAt) {
            entries++;
        }
    }
}
