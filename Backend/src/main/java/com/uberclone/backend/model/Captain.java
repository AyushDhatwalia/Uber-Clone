package com.uberclone.backend.model;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "captains", indexes = @Index(name = "idx_captains_h3_index", columnList = "h3_index"))
public class Captain {
    @Id
    private String id;

    @Embedded
    private FullName fullname;

    @Column(nullable = false, unique = true)
    private String email;

    @JsonIgnore
    @Column(nullable = false)
    private String password;

    private String socketId;
    private String status = "inactive";

    @Column(nullable = false, columnDefinition = "integer default 0")
    private int tokenVersion = 0;


    @Embedded
    private Vehicle vehicle;

    @Embedded
    private Location location;

    @Column(name = "h3_index")
    private String h3Index;

    @Column(columnDefinition = "integer default 0")
    private Integer ridesCompleted = 0;

    @Column(columnDefinition = "double precision default 0.0")
    private Double totalEarnings = 0.0;

    @Column(columnDefinition = "double precision default 5.0")
    private Double rating = 5.0;

    @PrePersist
    void assignId() {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
    }
}
