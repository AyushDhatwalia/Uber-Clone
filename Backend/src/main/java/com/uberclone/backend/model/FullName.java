package com.uberclone.backend.model;

import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Embeddable
public class FullName {
    @Size(min = 3, message = "First name must be at least 3 characters long")
    private String firstname;

    @Size(min = 3, message = "Last name must be at least 3 characters long")
    private String lastname;
}
