package com.uberclone.backend.model;

import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Embeddable
public class Vehicle {
    @NotBlank
    @Size(min = 3, message = "Color must be at least 3 characters long")
    private String color;

    @NotBlank
    @Size(min = 3, message = "Plate must be at least 3 characters long")
    private String plate;

    @Min(value = 1, message = "Capacity must be at least 1")
    private Integer capacity;

    @Pattern(regexp = "car|motorcycle|auto", message = "Invalid vehicle type")
    private String vehicleType;
}
