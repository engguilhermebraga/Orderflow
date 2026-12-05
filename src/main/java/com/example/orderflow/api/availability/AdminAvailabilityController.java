package com.example.orderflow.api.availability;

import com.example.orderflow.application.availability.AvailabilityBlockResponse;
import com.example.orderflow.application.availability.OperatingConfigurationResponse;
import com.example.orderflow.application.availability.OperatingConfigurationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminAvailabilityController {
    private final OperatingConfigurationService configurationService;

    public AdminAvailabilityController(OperatingConfigurationService configurationService) {
        this.configurationService = configurationService;
    }

    @GetMapping("/operating-configuration")
    public OperatingConfigurationResponse getConfiguration() {
        return configurationService.getConfiguration();
    }

    @PutMapping("/operating-configuration")
    public OperatingConfigurationResponse updateConfiguration(
            @Valid @RequestBody UpdateOperatingConfigurationRequest request) {
        return configurationService.updateConfiguration(request.toCommand());
    }

    @PostMapping("/availability/blocks")
    @ResponseStatus(HttpStatus.CREATED)
    public AvailabilityBlockResponse createBlock(
            @Valid @RequestBody CreateAvailabilityBlockRequest request) {
        return configurationService.createBlock(request.toCommand());
    }
}
