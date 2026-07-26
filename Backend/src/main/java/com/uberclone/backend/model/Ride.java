package com.uberclone.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "rides")
public class Ride {
    @Id
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "captain_id")
    private String captainId;

    @Column(nullable = false)
    private String pickup;

    @Column(nullable = false)
    private String destination;

    @Column(nullable = false)
    private Integer fare;
    private String status = "pending";
    private Long duration;
    private Long distance;
    private String paymentID;
    private String orderId;
    private String signature;
    private String otp;

    private Double pickupLat;
    private Double pickupLng;
    private Double destLat;
    private Double destLng;

    @PrePersist
    void assignId() {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
    }
}
