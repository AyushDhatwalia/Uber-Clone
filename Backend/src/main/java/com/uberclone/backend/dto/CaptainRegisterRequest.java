package com.uberclone.backend.dto;

import com.uberclone.backend.model.FullName;
import com.uberclone.backend.model.Vehicle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CaptainRegisterRequest {
    @Valid
    private FullName fullname;

    @Email(message = "Invalid Email")
    @NotBlank
    private String email;

    @Size(min = 6, message = "Password must be at least 6 characters long")
    private String password;

    @Valid
    private Vehicle vehicle;
}
