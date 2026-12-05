package com.example.orderflow.application.availability;

import com.example.orderflow.domain.availability.AvailabilityBlock;
import com.example.orderflow.domain.availability.AvailabilityBlockType;
import com.example.orderflow.domain.availability.OperatingHours;
import com.example.orderflow.domain.availability.SlotCapacity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AvailabilityRepository {
    Optional<OperatingConfiguration> findActiveConfiguration(UUID companyId);

    List<AvailabilityBlock> findBlocks(UUID companyId, Instant startsAt, Instant endsAt);

    List<SlotCapacity> findSlotCapacities(UUID companyId, Instant startsAt, Instant endsAt);

    OperatingConfiguration saveConfiguration(
            UUID companyId,
            UUID actorUserId,
            int expectedVersion,
            String timezone,
            int cancellationCutoffMinutes,
            int slotDurationMinutes,
            int minimumLeadTimeMinutes,
            int slotCapacity,
            List<OperatingHours> weeklyHours);

    AvailabilityBlockEntry createBlock(
            UUID companyId,
            UUID actorUserId,
            AvailabilityBlockType type,
            Instant startsAt,
            Instant endsAt,
            String reason);
}
