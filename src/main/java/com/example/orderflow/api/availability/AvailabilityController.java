package com.example.orderflow.api.availability;

import com.example.orderflow.application.availability.AvailabilityQueryService;
import com.example.orderflow.application.availability.AvailabilityResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/availability")
public class AvailabilityController {
    private final AvailabilityQueryService queryService;

    public AvailabilityController(AvailabilityQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    public AvailabilityResponse findByDate(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return queryService.findAvailability(date);
    }
}
