package com.example.orderflow.api.order;

import com.example.orderflow.domain.order.OrderRole;
import com.example.orderflow.domain.order.OrderStatus;
import com.example.orderflow.security.OrderflowPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class OrderApiIntegrationTest {
    private static final UUID COMPANY_A = UUID.randomUUID();
    private static final UUID COMPANY_B = UUID.randomUUID();
    private static final UUID CLIENT_A = UUID.randomUUID();
    private static final UUID CLIENT_B = UUID.randomUUID();
    private static final UUID OPERATOR_A = UUID.randomUUID();
    private static final UUID SLOT_A = UUID.randomUUID();
    private static final UUID SLOT_B = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        SecurityContextHolder.clearContext();
        jdbc.update("DELETE FROM custody_action");
        jdbc.update("DELETE FROM order_history");
        jdbc.update("DELETE FROM order_item");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM product");
        jdbc.update("DELETE FROM availability_slot");
        jdbc.update("DELETE FROM availability_block");
        jdbc.update("DELETE FROM operating_hours");
        jdbc.update("DELETE FROM operating_configuration");
        jdbc.update("DELETE FROM company_member");
        jdbc.update("DELETE FROM company");
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void clientListIsScopedToOwnOrdersAndFiltersByStatus() throws Exception {
        seedTenant(COMPANY_A, SLOT_A, 60, Instant.now().plusSeconds(7200));
        seedMembership(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);
        seedMembership(COMPANY_A, CLIENT_B, OrderRole.CLIENTE);
        UUID clientOrder = seedOrder(COMPANY_A, SLOT_A, CLIENT_A, OrderStatus.PENDENTE, Instant.now().plusSeconds(7200));
        seedOrder(COMPANY_A, SLOT_A, CLIENT_B, OrderStatus.PENDENTE, Instant.now().plusSeconds(7200));

        authenticate(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);
        mockMvc.perform(get("/api/v1/orders")
                        .param("status", "PENDENTE")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id", is(clientOrder.toString())))
                .andExpect(jsonPath("$.totalElements", is(1)));

        Instant from = Instant.now().plusSeconds(3600);
        Instant to = Instant.now().plusSeconds(10800);
        mockMvc.perform(get("/api/v1/orders")
                        .param("from", from.toString())
                        .param("to", to.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));
    }

    @Test
    void clientCannotUseKnownForeignOrderIdToCancelIt() throws Exception {
        seedTenant(COMPANY_A, SLOT_A, 60, Instant.now().plusSeconds(7200));
        seedMembership(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);
        seedMembership(COMPANY_A, CLIENT_B, OrderRole.CLIENTE);
        UUID clientAOrder = seedOrder(
                COMPANY_A, SLOT_A, CLIENT_A, OrderStatus.PENDENTE, Instant.now().plusSeconds(7200));
        authenticate(COMPANY_A, CLIENT_B, OrderRole.CLIENTE);

        mockMvc.perform(post("/api/v1/orders/{id}/transitions", clientAOrder)
                        .contentType("application/json")
                        .content("""
                                {"targetStatus":"CANCELADO","expectedVersion":0}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("RESOURCE_NOT_FOUND")));

        assertEquals(OrderStatus.PENDENTE.name(), jdbc.queryForObject(
                "SELECT status FROM orders WHERE company_id = ? AND id = ?",
                String.class,
                COMPANY_A,
                clientAOrder));
    }

    @Test
    void operatorsSeeTenantOrdersButNotAnotherTenant() throws Exception {
        seedTenant(COMPANY_A, SLOT_A, 60, Instant.now().plusSeconds(7200));
        seedTenant(COMPANY_B, SLOT_B, 60, Instant.now().plusSeconds(7200));
        seedMembership(COMPANY_A, OPERATOR_A, OrderRole.ATENDENTE);
        seedMembership(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);
        seedMembership(COMPANY_B, CLIENT_B, OrderRole.CLIENTE);
        UUID localOrder = seedOrder(COMPANY_A, SLOT_A, CLIENT_A, OrderStatus.PENDENTE, Instant.now().plusSeconds(7200));
        seedOrder(COMPANY_B, SLOT_B, CLIENT_B, OrderStatus.PENDENTE, Instant.now().plusSeconds(7200));

        authenticate(COMPANY_A, OPERATOR_A, OrderRole.ATENDENTE);
        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id", is(localOrder.toString())));
    }

    @Test
    void cancellationAfterCutoffDoesNotChangeOrderHistoryOrCapacity() throws Exception {
        seedTenant(COMPANY_A, SLOT_A, 60, Instant.now().plusSeconds(1800));
        seedMembership(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);
        UUID orderId = seedOrder(
                COMPANY_A, SLOT_A, CLIENT_A, OrderStatus.PENDENTE, Instant.now().plusSeconds(1800));
        authenticate(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);

        mockMvc.perform(post("/api/v1/orders/{id}/transitions", orderId)
                        .contentType("application/json")
                        .content("""
                                {"targetStatus":"CANCELADO","reason":"Mudança de planos","expectedVersion":0}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("ORDER_CANCELLATION_WINDOW_CLOSED")));

        assertEquals(OrderStatus.PENDENTE.name(), jdbc.queryForObject(
                "SELECT status FROM orders WHERE company_id = ? AND id = ?",
                String.class,
                COMPANY_A,
                orderId));
        assertEquals(0, count("SELECT COUNT(*) FROM order_history"));
        assertEquals(1, countForSlot(SLOT_A));
        assertEquals(0, count("SELECT COUNT(*) FROM custody_action"));
    }

    @Test
    void validCancellationWritesHistoryReleasesCapacityAndRecordsRefundIntent() throws Exception {
        seedTenant(COMPANY_A, SLOT_A, 60, Instant.now().plusSeconds(10800));
        seedMembership(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);
        UUID orderId = seedOrder(
                COMPANY_A, SLOT_A, CLIENT_A, OrderStatus.CONFIRMADO, Instant.now().plusSeconds(10800));
        authenticate(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);

        mockMvc.perform(post("/api/v1/orders/{id}/transitions", orderId)
                        .contentType("application/json")
                        .content("""
                                {"targetStatus":"CANCELADO","reason":"Cliente solicitou","expectedVersion":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CANCELADO")))
                .andExpect(jsonPath("$.version", is(1)));

        assertEquals(1, countByOrder("order_history", orderId));
        assertEquals("CLIENTE", jdbc.queryForObject(
                "SELECT actor_role FROM order_history WHERE order_id = ?",
                String.class,
                orderId));
        assertEquals("Cliente solicitou", jdbc.queryForObject(
                "SELECT reason FROM order_history WHERE order_id = ?",
                String.class,
                orderId));
        assertEquals(0, countForSlot(SLOT_A));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM custody_action WHERE order_id = ? AND action = 'REFUND_REQUESTED'",
                Integer.class,
                orderId));
    }

    @Test
    void completionWritesReleaseIntentAndReleasesCapacity() throws Exception {
        seedTenant(COMPANY_A, SLOT_A, 60, Instant.now().plusSeconds(10800));
        seedMembership(COMPANY_A, OPERATOR_A, OrderRole.ATENDENTE);
        seedMembership(COMPANY_A, CLIENT_A, OrderRole.CLIENTE);
        UUID orderId = seedOrder(
                COMPANY_A, SLOT_A, CLIENT_A, OrderStatus.EM_PREPARACAO, Instant.now().plusSeconds(10800));
        authenticate(COMPANY_A, OPERATOR_A, OrderRole.ATENDENTE);

        mockMvc.perform(post("/api/v1/orders/{id}/transitions", orderId)
                        .contentType("application/json")
                        .content("""
                                {"targetStatus":"CONCLUIDO","expectedVersion":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CONCLUIDO")));

        assertEquals(0, countForSlot(SLOT_A));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM custody_action WHERE order_id = ? AND action = 'RELEASE_REQUESTED'",
                Integer.class,
                orderId));
        assertEquals(OrderStatus.CONCLUIDO.name(), jdbc.queryForObject(
                "SELECT to_status FROM order_history WHERE order_id = ?",
                String.class,
                orderId));
    }

    @Test
    void clientCanCreateAndReadOwnOrderButCannotReadAnotherClientsOrder() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID clientA = UUID.randomUUID();
        UUID clientB = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Instant scheduledStart = seedOrderCreationTenant(companyId, 2);
        seedMembership(companyId, clientA, OrderRole.CLIENTE);
        seedMembership(companyId, clientB, OrderRole.CLIENTE);
        seedProduct(companyId, productId, "SKU-ORDER", "Produto", new BigDecimal("17.5000"), true);
        authenticate(companyId, clientA, OrderRole.CLIENTE);

        var result = mockMvc.perform(post("/api/v1/orders")
                        .contentType("application/json")
                        .content(createOrderJson(scheduledStart, productId, 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDENTE")))
                .andExpect(jsonPath("$.currency", is("BRL")))
                .andExpect(jsonPath("$.subtotal", is("35.0000")))
                .andExpect(jsonPath("$.total", is("35.0000")))
                .andReturn();
        String location = result.getResponse().getHeader("Location");
        UUID orderId = UUID.fromString(location.substring(location.lastIndexOf('/') + 1));

        mockMvc.perform(get("/api/v1/orders/{id}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(orderId.toString())))
                .andExpect(jsonPath("$.items[0].unitPrice", is("17.5000")));
        assertEquals(1, countByOrder("order_history", orderId));
        assertEquals("CREATED", jdbc.queryForObject(
                "SELECT action FROM order_history WHERE order_id = ?",
                String.class,
                orderId));

        authenticate(companyId, clientB, OrderRole.CLIENTE);
        mockMvc.perform(get("/api/v1/orders/{id}", orderId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("RESOURCE_NOT_FOUND")));
    }

    @Test
    void concurrentRequestsForLastSlotCreateExactlyOneOrder() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID clientA = UUID.randomUUID();
        UUID clientB = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Instant scheduledStart = seedOrderCreationTenant(companyId, 1);
        seedMembership(companyId, clientA, OrderRole.CLIENTE);
        seedMembership(companyId, clientB, OrderRole.CLIENTE);
        seedProduct(companyId, productId, "SKU-RACE", "Produto", new BigDecimal("10.00"), true);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startGate = new CountDownLatch(1);
        try {
            Future<Integer> first = executor.submit(
                    () -> {
                        startGate.await();
                        return createOrderAs(companyId, clientA, scheduledStart, productId);
                    });
            Future<Integer> second = executor.submit(
                    () -> {
                        startGate.await();
                        return createOrderAs(companyId, clientB, scheduledStart, productId);
                    });
            startGate.countDown();
            List<Integer> statuses = List.of(first.get(), second.get());

            assertEquals(1, statuses.stream().filter(statusCode -> statusCode == 201).count());
            assertEquals(1, statuses.stream().filter(statusCode -> statusCode == 409).count());
            assertEquals(1, count("SELECT COUNT(*) FROM orders"));
            assertEquals(1, count("SELECT COUNT(*) FROM order_history WHERE action = 'CREATED'"));
            assertEquals(1, jdbc.queryForObject(
                    "SELECT reserved_count FROM availability_slot WHERE company_id = ?",
                    Integer.class,
                    companyId));
        } finally {
            executor.shutdownNow();
        }
    }

    private Instant seedOrderCreationTenant(UUID companyId, int capacity) {
        UUID configurationId = UUID.randomUUID();
        LocalDate scheduledDate = LocalDate.now(ZoneOffset.UTC).plusDays(2);
        Instant scheduledStart = scheduledDate.atTime(12, 0).toInstant(ZoneOffset.UTC);
        jdbc.update(
                "INSERT INTO company (id, name, timezone) VALUES (?, ?, 'UTC')",
                companyId,
                "Tenant de criação");
        jdbc.update(
                """
                INSERT INTO operating_configuration (
                    id, company_id, version, cancellation_cutoff_minutes, timezone,
                    slot_duration_minutes, minimum_lead_time_minutes, slot_capacity, status
                ) VALUES (?, ?, 1, 0, 'UTC', 60, 60, ?, 'ACTIVE')
                """,
                configurationId,
                companyId,
                capacity);
        jdbc.update(
                """
                INSERT INTO operating_hours (company_id, configuration_id, weekday, opens_at, closes_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                companyId,
                configurationId,
                scheduledDate.getDayOfWeek().getValue(),
                java.sql.Time.valueOf(LocalTime.of(12, 0)),
                java.sql.Time.valueOf(LocalTime.of(14, 0)));
        return scheduledStart;
    }

    private void seedProduct(
            UUID companyId, UUID productId, String sku, String name, BigDecimal price, boolean active) {
        jdbc.update(
                """
                INSERT INTO product (id, company_id, sku, name, unit_price, currency, active)
                VALUES (?, ?, ?, ?, ?, 'BRL', ?)
                """,
                productId,
                companyId,
                sku,
                name,
                price,
                active);
    }

    private String createOrderJson(Instant scheduledStart, UUID productId, int quantity) {
        return """
                {"scheduledStartAt":"%s","items":[{"productId":"%s","quantity":%d}]}
                """.formatted(scheduledStart, productId, quantity);
    }

    private int createOrderAs(
            UUID companyId, UUID clientId, Instant scheduledStart, UUID productId) throws Exception {
        authenticate(companyId, clientId, OrderRole.CLIENTE);
        try {
            return mockMvc.perform(post("/api/v1/orders")
                            .contentType("application/json")
                            .content(createOrderJson(scheduledStart, productId, 1)))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void seedTenant(
            UUID companyId, UUID slotId, int cancellationCutoffMinutes, Instant slotStart) {
        UUID configurationId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO company (id, name, timezone) VALUES (?, ?, ?)",
                companyId,
                "Tenant de teste",
                "America/Sao_Paulo");
        jdbc.update(
                """
                INSERT INTO operating_configuration
                    (id, company_id, version, cancellation_cutoff_minutes, timezone, status)
                VALUES (?, ?, 1, ?, 'America/Sao_Paulo', 'ACTIVE')
                """,
                configurationId,
                companyId,
                cancellationCutoffMinutes);
        jdbc.update(
                """
                INSERT INTO availability_slot
                    (id, company_id, configuration_id, starts_at, ends_at, capacity, reserved_count)
                VALUES (?, ?, ?, ?, ?, 8, 0)
                """,
                slotId,
                companyId,
                configurationId,
                Timestamp.from(slotStart),
                Timestamp.from(slotStart.plusSeconds(1800)));
    }

    private void seedMembership(UUID companyId, UUID userId, OrderRole role) {
        jdbc.update(
                "INSERT INTO company_member (company_id, user_id, role, status) VALUES (?, ?, ?, 'ACTIVE')",
                companyId,
                userId,
                role.name());
    }

    private UUID seedOrder(
            UUID companyId, UUID slotId, UUID customerId, OrderStatus orderStatus, Instant scheduledStart) {
        UUID id = UUID.randomUUID();
        Instant createdAt = Instant.now().minusSeconds(120);
        jdbc.update(
                "UPDATE availability_slot SET starts_at = ?, ends_at = ? WHERE company_id = ? AND id = ?",
                Timestamp.from(scheduledStart),
                Timestamp.from(scheduledStart.plusSeconds(1800)),
                companyId,
                slotId);
        jdbc.update(
                """
                INSERT INTO orders (
                    id, company_id, customer_user_id, availability_slot_id, order_number,
                    status, currency, subtotal, total, version, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, 'BRL', ?, ?, 0, ?, ?)
                """,
                id,
                companyId,
                customerId,
                slotId,
                "OF-" + id.toString().substring(0, 8),
                orderStatus.name(),
                BigDecimal.TEN,
                BigDecimal.TEN,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt));
        jdbc.update(
                "UPDATE availability_slot SET reserved_count = reserved_count + 1 WHERE company_id = ? AND id = ?",
                companyId,
                slotId);
        UUID productId = UUID.randomUUID();
        seedProduct(companyId, productId, "SKU-TEST-" + id, "Item de teste", BigDecimal.TEN, true);
        jdbc.update(
                """
                INSERT INTO order_item (
                    id, company_id, order_id, product_id, line_number, product_sku_snapshot,
                    product_name_snapshot, quantity, unit_price, line_total
                ) VALUES (?, ?, ?, ?, 1, 'SKU-TEST', 'Item de teste', 1, 10, 10)
                """,
                UUID.randomUUID(),
                companyId,
                id,
                productId);
        return id;
    }

    private void authenticate(UUID companyId, UUID userId, OrderRole role) {
        OrderflowPrincipal principal = new OrderflowPrincipal(companyId, userId, role);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, "test", List.of()));
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    private int countForSlot(UUID slotId) {
        return jdbc.queryForObject(
                "SELECT reserved_count FROM availability_slot WHERE id = ?",
                Integer.class,
                slotId);
    }

    private int countByOrder(String table, UUID orderId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE order_id = ?",
                Integer.class,
                orderId);
    }

}
