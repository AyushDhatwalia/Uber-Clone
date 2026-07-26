package com.uberclone.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateRideRequest {
    @NotBlank
    @Size(min = 3, message = "Invalid pickup address")
    private String pickup;

    @NotBlank
    @Size(min = 3, message = "Invalid destination address")
    private String destination;

    @Pattern(regexp = "auto|car|moto", message = "Invalid vehicle type")
    private String vehicleType;
}
