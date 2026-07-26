package com.uberclone.backend.dto;

import com.uberclone.backend.model.Location;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CaptainLocationRequest {
    private String userId;
    private Location location;
}
