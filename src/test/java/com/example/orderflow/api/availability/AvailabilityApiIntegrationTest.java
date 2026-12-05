package com.example.orderflow.api.availability;

import com.example.orderflow.domain.order.OrderRole;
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

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class AvailabilityApiIntegrationTest {
    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final UUID CLIENT_ID = UUID.randomUUID();
    private static final UUID CONFIGURATION_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        SecurityContextHolder.clearContext();
        jdbc.update("DELETE FROM custody_action WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM order_history WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM order_item WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM orders WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM availability_slot WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM availability_block WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM operating_hours WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM operating_configuration WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM company_member WHERE company_id = ?", COMPANY_ID);
        jdbc.update("DELETE FROM company WHERE id = ?", COMPANY_ID);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void availabilityEndpointReturnsConfiguredSlotsAndRemainingCapacity() throws Exception {
        LocalDate date = LocalDate.now(ZoneOffset.UTC).plusDays(3);
        seedTenant();
        seedMembership(CLIENT_ID, OrderRole.CLIENTE);
        jdbc.update(
                """
                INSERT INTO operating_hours (company_id, configuration_id, weekday, opens_at, closes_at)
                VALUES (?, ?, ?, '09:00', '11:00')
                """,
                COMPANY_ID,
                CONFIGURATION_ID,
                date.getDayOfWeek().getValue());
        Instant firstStart = date.atTime(9, 0).toInstant(ZoneOffset.UTC);
        UUID slotId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO availability_slot (
                    id, company_id, configuration_id, starts_at, ends_at, capacity, reserved_count
                ) VALUES (?, ?, ?, ?, ?, 2, 1)
                """,
                slotId,
                COMPANY_ID,
                CONFIGURATION_ID,
                Timestamp.from(firstStart),
                Timestamp.from(firstStart.plusSeconds(3600)));
        jdbc.update(
                """
                INSERT INTO orders (
                    id, company_id, customer_user_id, availability_slot_id, order_number,
                    status, currency, subtotal, total, version, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, 'PENDENTE', 'BRL', 1, 1, 0, ?, ?)
                """,
                UUID.randomUUID(),
                COMPANY_ID,
                CLIENT_ID,
                slotId,
                "OF-AVAILABILITY-1",
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()));
        authenticate(CLIENT_ID, OrderRole.CLIENTE);

        mockMvc.perform(get("/api/v1/availability").param("date", date.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date", is(date.toString())))
                .andExpect(jsonPath("$.timezone", is("UTC")))
                .andExpect(jsonPath("$.slots", hasSize(2)))
                .andExpect(jsonPath("$.slots[0].availableCapacity", is(1)))
                .andExpect(jsonPath("$.slots[1].availableCapacity", is(3)));
    }

    @Test
    void administrativeAvailabilityRoutesRequireAdmin() throws Exception {
        seedTenant();
        seedMembership(CLIENT_ID, OrderRole.CLIENTE);
        authenticate(CLIENT_ID, OrderRole.CLIENTE);
        mockMvc.perform(get("/api/v1/admin/operating-configuration"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
        mockMvc.perform(put("/api/v1/admin/operating-configuration")
                        .contentType("application/json")
                        .content("""
                                {
                                  "expectedVersion": 1,
                                  "timezone": "UTC",
                                  "cancellationCutoffMinutes": 60,
                                  "slotDurationMinutes": 30,
                                  "minimumLeadTimeMinutes": 90,
                                  "slotCapacity": 4,
                                  "weeklyHours": []
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
        mockMvc.perform(post("/api/v1/admin/availability/blocks")
                        .contentType("application/json")
                        .content("""
                                {
                                  "date": "2030-01-07",
                                  "type": "HOLIDAY",
                                  "reason": "Feriado municipal"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
    }

    @Test
    void adminCanCreateBlockAndPublishVersionedConfiguration() throws Exception {
        seedTenant();
        seedMembership(ADMIN_ID, OrderRole.ADMIN);
        authenticate(ADMIN_ID, OrderRole.ADMIN);

        mockMvc.perform(put("/api/v1/admin/operating-configuration")
                        .contentType("application/json")
                        .content("""
                                {
                                  "expectedVersion": 1,
                                  "timezone": "UTC",
                                  "cancellationCutoffMinutes": 60,
                                  "slotDurationMinutes": 30,
                                  "minimumLeadTimeMinutes": 90,
                                  "slotCapacity": 4,
                                  "weeklyHours": [
                                    {
                                      "weekday": 1,
                                      "opensAt": "09:00:00",
                                      "closesAt": "17:00:00"
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version", is(2)))
                .andExpect(jsonPath("$.slotCapacity", is(4)))
                .andExpect(jsonPath("$.weeklyHours", hasSize(1)));
        assertEquals("RETIRED", jdbc.queryForObject(
                "SELECT status FROM operating_configuration WHERE company_id = ? AND version = 1",
                String.class,
                COMPANY_ID));

        mockMvc.perform(post("/api/v1/admin/availability/blocks")
                        .contentType("application/json")
                        .content("""
                                {
                                  "date": "2030-01-07",
                                  "type": "HOLIDAY",
                                  "startTime": "12:00:00",
                                  "endTime": "13:00:00",
                                  "reason": "Feriado municipal"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type", is("HOLIDAY")));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM availability_block WHERE company_id = ?",
                Integer.class,
                COMPANY_ID));
    }

    private void seedTenant() {
        jdbc.update(
                "INSERT INTO company (id, name, timezone) VALUES (?, ?, 'UTC')",
                COMPANY_ID,
                "Tenant de disponibilidade");
        jdbc.update(
                """
                INSERT INTO operating_configuration (
                    id, company_id, version, cancellation_cutoff_minutes, timezone,
                    slot_duration_minutes, minimum_lead_time_minutes, slot_capacity, status
                ) VALUES (?, ?, 1, 60, 'UTC', 60, 0, 3, 'ACTIVE')
                """,
                CONFIGURATION_ID,
                COMPANY_ID);
    }

    private void seedMembership(UUID userId, OrderRole role) {
        jdbc.update(
                "INSERT INTO company_member (company_id, user_id, role, status) VALUES (?, ?, ?, 'ACTIVE')",
                COMPANY_ID,
                userId,
                role.name());
    }

    private void authenticate(UUID userId, OrderRole role) {
        OrderflowPrincipal principal = new OrderflowPrincipal(COMPANY_ID, userId, role);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, "test", List.of()));
    }
}
