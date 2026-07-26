package com.uberclone.backend.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SocketJoinRequest {
    private String userId;
    private String userType;
}
