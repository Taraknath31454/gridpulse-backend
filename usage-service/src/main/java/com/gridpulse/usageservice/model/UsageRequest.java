package com.gridpulse.usageservice.model;

import java.time.Instant;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UsageRequest(
        @NotBlank @Size(max = 128) @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._-]*") String id,
        @NotBlank @Size(max = 255) @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._-]*") String meterId,
        @NotNull @PastOrPresent Instant timestamp,
        @NotNull @PositiveOrZero @DecimalMax("1000000000") Double powerKw,
        @NotNull @PositiveOrZero @DecimalMax("1000000000") Double energyKwh,
        @NotNull @PositiveOrZero @DecimalMax("1000000000") Double voltage,
        @NotNull @PositiveOrZero @DecimalMax("1000000000") Double frequency,
        @NotNull @PositiveOrZero @DecimalMax("1") Double powerFactor) {
}

