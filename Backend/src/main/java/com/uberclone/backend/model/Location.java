package com.uberclone.backend.model;

import jakarta.persistence.Embeddable;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Embeddable
public class Location {
    private Double ltd;
    private Double lng;

    public Location(Double ltd, Double lng) {
        this.ltd = ltd;
        this.lng = lng;
    }
}
