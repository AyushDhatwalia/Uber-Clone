package com.uberclone.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RideIdRequest {
    @NotBlank(message = "Invalid ride id")
    private String rideId;
}
