package com.example.orderflow.infrastructure.availability;

import com.example.orderflow.application.availability.AvailabilityBlockEntry;
import com.example.orderflow.application.availability.AvailabilityRepository;
import com.example.orderflow.application.availability.OperatingConfiguration;
import com.example.orderflow.domain.availability.AvailabilityBlock;
import com.example.orderflow.domain.availability.AvailabilityBlockType;
import com.example.orderflow.domain.availability.OperatingConfigurationNotFoundException;
import com.example.orderflow.domain.availability.OperatingConfigurationVersionConflictException;
import com.example.orderflow.domain.availability.OperatingHours;
import com.example.orderflow.domain.availability.SlotCapacity;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Time;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcAvailabilityRepository implements AvailabilityRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public JdbcAvailabilityRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<OperatingConfiguration> findActiveConfiguration(UUID companyId) {
        List<OperatingConfiguration> configurations = jdbc.query(
                """
                SELECT id, company_id, version, timezone, cancellation_cutoff_minutes,
                       slot_duration_minutes, minimum_lead_time_minutes, slot_capacity
                FROM operating_configuration
                WHERE company_id = :companyId AND status = 'ACTIVE'
                """,
                new MapSqlParameterSource("companyId", companyId),
                (rs, rowNum) -> new OperatingConfiguration(
                        rs.getObject("id", UUID.class),
                        rs.getObject("company_id", UUID.class),
                        rs.getInt("version"),
                        rs.getString("timezone"),
                        (Integer) rs.getObject("cancellation_cutoff_minutes"),
                        (Integer) rs.getObject("slot_duration_minutes"),
                        (Integer) rs.getObject("minimum_lead_time_minutes"),
                        (Integer) rs.getObject("slot_capacity"),
                        List.of()));
        if (configurations.isEmpty()) {
            return Optional.empty();
        }
        OperatingConfiguration configuration = configurations.getFirst();
        return Optional.of(new OperatingConfiguration(
                configuration.id(),
                configuration.companyId(),
                configuration.version(),
                configuration.timezone(),
                configuration.cancellationCutoffMinutes(),
                configuration.slotDurationMinutes(),
                configuration.minimumLeadTimeMinutes(),
                configuration.slotCapacity(),
                findOperatingHours(configuration.companyId(), configuration.id())));
    }

    @Override
    public List<AvailabilityBlock> findBlocks(UUID companyId, Instant startsAt, Instant endsAt) {
        return jdbc.query(
                """
                SELECT starts_at, ends_at
                FROM availability_block
                WHERE company_id = :companyId
                  AND starts_at < :endsAt
                  AND ends_at > :startsAt
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", companyId)
                        .addValue("startsAt", Timestamp.from(startsAt))
                        .addValue("endsAt", Timestamp.from(endsAt)),
                (rs, rowNum) -> new AvailabilityBlock(
                        rs.getTimestamp("starts_at").toInstant(),
                        rs.getTimestamp("ends_at").toInstant()));
    }

    @Override
    public List<SlotCapacity> findSlotCapacities(UUID companyId, Instant startsAt, Instant endsAt) {
        return jdbc.query(
                """
                SELECT starts_at, ends_at, capacity, reserved_count
                FROM availability_slot
                WHERE company_id = :companyId
                  AND starts_at >= :startsAt
                  AND starts_at < :endsAt
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", companyId)
                        .addValue("startsAt", Timestamp.from(startsAt))
                        .addValue("endsAt", Timestamp.from(endsAt)),
                (rs, rowNum) -> new SlotCapacity(
                        rs.getTimestamp("starts_at").toInstant(),
                        rs.getTimestamp("ends_at").toInstant(),
                        rs.getInt("capacity"),
                        rs.getInt("reserved_count")));
    }

    @Override
    public OperatingConfiguration saveConfiguration(
            UUID companyId,
            UUID actorUserId,
            int expectedVersion,
            String timezone,
            int cancellationCutoffMinutes,
            int slotDurationMinutes,
            int minimumLeadTimeMinutes,
            int slotCapacity,
            List<OperatingHours> weeklyHours) {
        List<UUID> tenantRows = jdbc.query(
                "SELECT id FROM company WHERE id = :companyId FOR UPDATE",
                new MapSqlParameterSource("companyId", companyId),
                (rs, rowNum) -> rs.getObject("id", UUID.class));
        if (tenantRows.isEmpty()) {
            throw new OperatingConfigurationNotFoundException();
        }

        List<Integer> activeVersions = jdbc.query(
                """
                SELECT version FROM operating_configuration
                WHERE company_id = :companyId AND status = 'ACTIVE'
                """,
                new MapSqlParameterSource("companyId", companyId),
                (rs, rowNum) -> rs.getInt("version"));
        int currentVersion = activeVersions.isEmpty() ? 0 : activeVersions.getFirst();
        if (currentVersion != expectedVersion) {
            throw new OperatingConfigurationVersionConflictException();
        }
        if (currentVersion > 0) {
            jdbc.update(
                    """
                    UPDATE operating_configuration
                    SET status = 'RETIRED'
                    WHERE company_id = :companyId AND version = :version AND status = 'ACTIVE'
                    """,
                    new MapSqlParameterSource()
                            .addValue("companyId", companyId)
                            .addValue("version", currentVersion));
        }

        UUID configurationId = UUID.randomUUID();
        int nextVersion = currentVersion + 1;
        jdbc.update(
                """
                INSERT INTO operating_configuration (
                    id, company_id, version, cancellation_cutoff_minutes, timezone,
                    slot_duration_minutes, minimum_lead_time_minutes, slot_capacity,
                    created_by, status
                ) VALUES (
                       :id, :companyId, :version, :cancellationCutoffMinutes, :timezone,
                       :slotDurationMinutes, :minimumLeadTimeMinutes, :slotCapacity,
                       :actorUserId, 'ACTIVE'
                )
                """,
                new MapSqlParameterSource()
                        .addValue("id", configurationId)
                        .addValue("companyId", companyId)
                        .addValue("version", nextVersion)
                        .addValue("cancellationCutoffMinutes", cancellationCutoffMinutes)
                        .addValue("timezone", timezone)
                        .addValue("slotDurationMinutes", slotDurationMinutes)
                        .addValue("minimumLeadTimeMinutes", minimumLeadTimeMinutes)
                        .addValue("slotCapacity", slotCapacity)
                        .addValue("actorUserId", actorUserId));
        insertOperatingHours(companyId, configurationId, weeklyHours);
        return findActiveConfiguration(companyId).orElseThrow(OperatingConfigurationNotFoundException::new);
    }

    @Override
    public AvailabilityBlockEntry createBlock(
            UUID companyId,
            UUID actorUserId,
            AvailabilityBlockType type,
            Instant startsAt,
            Instant endsAt,
            String reason) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO availability_block
                    (id, company_id, type, starts_at, ends_at, reason, created_by)
                VALUES
                    (:id, :companyId, :type, :startsAt, :endsAt, :reason, :actorUserId)
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("companyId", companyId)
                        .addValue("type", type.name())
                        .addValue("startsAt", Timestamp.from(startsAt))
                        .addValue("endsAt", Timestamp.from(endsAt))
                        .addValue("reason", reason)
                        .addValue("actorUserId", actorUserId));
        return new AvailabilityBlockEntry(id, type, startsAt, endsAt, reason);
    }

    private List<OperatingHours> findOperatingHours(UUID companyId, UUID configurationId) {
        return jdbc.query(
                """
                SELECT weekday, opens_at, closes_at
                FROM operating_hours
                WHERE company_id = :companyId AND configuration_id = :configurationId
                ORDER BY weekday, opens_at
                """,
                new MapSqlParameterSource()
                        .addValue("companyId", companyId)
                        .addValue("configurationId", configurationId),
                (rs, rowNum) -> new OperatingHours(
                        DayOfWeek.of(rs.getInt("weekday")),
                        rs.getTime("opens_at").toLocalTime(),
                        rs.getTime("closes_at").toLocalTime()));
    }

    private void insertOperatingHours(
            UUID companyId, UUID configurationId, List<OperatingHours> weeklyHours) {
        for (OperatingHours hours : weeklyHours) {
            jdbc.update(
                    """
                    INSERT INTO operating_hours
                        (company_id, configuration_id, weekday, opens_at, closes_at)
                    VALUES
                        (:companyId, :configurationId, :weekday, :opensAt, :closesAt)
                    """,
                    new MapSqlParameterSource()
                            .addValue("companyId", companyId)
                            .addValue("configurationId", configurationId)
                            .addValue("weekday", hours.weekday().getValue())
                            .addValue("opensAt", Time.valueOf(hours.opensAt()))
                            .addValue("closesAt", Time.valueOf(hours.closesAt())));
        }
    }
}
