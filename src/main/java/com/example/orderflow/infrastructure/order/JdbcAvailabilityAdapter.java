package com.example.orderflow.infrastructure.order;

import com.example.orderflow.application.order.AvailabilityPort;
import com.example.orderflow.application.order.OrderReservationPort;
import com.example.orderflow.domain.order.SlotUnavailableException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

@Repository
public class JdbcAvailabilityAdapter implements AvailabilityPort, OrderReservationPort {
    private final NamedParameterJdbcTemplate jdbc;

    public JdbcAvailabilityAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void releaseReservedCapacity(UUID companyId, UUID slotId) {
        int updated = jdbc.update(
                """
                UPDATE availability_slot
                SET reserved_count = reserved_count - 1
                WHERE company_id = :companyId AND id = :slotId AND reserved_count > 0
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", companyId)
                        .addValue("slotId", slotId));
        if (updated != 1) {
            throw new OrderPersistenceInvariantException(
                    "A reserva de capacidade do pedido não pôde ser liberada.");
        }
    }

    @Override
    public UUID reserveCapacity(
            UUID companyId,
            UUID configurationId,
            java.time.Instant startsAt,
            java.time.Instant endsAt,
            int capacity) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("companyId", companyId)
                .addValue("startsAt", Timestamp.from(startsAt))
                .addValue("endsAt", Timestamp.from(endsAt));
        List<UUID> matchingSlots = findSlotIds(params);
        if (matchingSlots.isEmpty()) {
            jdbc.query(
                    "SELECT id FROM company WHERE id = :companyId FOR UPDATE",
                    params,
                    (rs, rowNum) -> rs.getObject("id", UUID.class));
            matchingSlots = findSlotIds(params);
            if (matchingSlots.isEmpty()) {
                UUID newSlotId = UUID.randomUUID();
                jdbc.update(
                        """
                        INSERT INTO availability_slot (
                            id, company_id, configuration_id, starts_at, ends_at, capacity, reserved_count
                        ) VALUES (
                            :slotId, :companyId, :configurationId, :startsAt, :endsAt, :capacity, 0
                        )
                        """,
                        new MapSqlParameterSource()
                                .addValue("slotId", newSlotId)
                                .addValue("companyId", companyId)
                                .addValue("configurationId", configurationId)
                                .addValue("startsAt", Timestamp.from(startsAt))
                                .addValue("endsAt", Timestamp.from(endsAt))
                                .addValue("capacity", capacity));
                matchingSlots = List.of(newSlotId);
            }
        }
        UUID slotId = matchingSlots.getFirst();
        int updated = jdbc.update(
                """
                UPDATE availability_slot
                SET reserved_count = reserved_count + 1
                WHERE company_id = :companyId AND id = :slotId
                  AND reserved_count < capacity
                  AND NOT EXISTS (
                      SELECT 1 FROM availability_block b
                      WHERE b.company_id = :companyId
                        AND b.starts_at < :endsAt AND b.ends_at > :startsAt
                  )
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", companyId)
                        .addValue("slotId", slotId)
                        .addValue("startsAt", java.sql.Timestamp.from(startsAt))
                        .addValue("endsAt", java.sql.Timestamp.from(endsAt)));
        if (updated != 1) {
            throw new SlotUnavailableException();
        }
        return slotId;
    }

    private List<UUID> findSlotIds(MapSqlParameterSource params) {
        return jdbc.query(
                """
                SELECT id FROM availability_slot
                WHERE company_id = :companyId AND starts_at = :startsAt AND ends_at = :endsAt
                """,
                params,
                (rs, rowNum) -> rs.getObject("id", UUID.class));
    }
}
