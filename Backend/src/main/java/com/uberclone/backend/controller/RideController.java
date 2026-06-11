package com.uberclone.backend.controller;

import com.uberclone.backend.application.service.CaptainLocationService;
import com.uberclone.backend.dto.CreateRideRequest;
import com.uberclone.backend.dto.RideIdRequest;
import com.uberclone.backend.model.Captain;
import com.uberclone.backend.model.Location;
import com.uberclone.backend.model.Ride;
import com.uberclone.backend.model.User;
import com.uberclone.backend.service.AuthService;
import com.uberclone.backend.service.MapService;
import com.uberclone.backend.service.RideService;
import com.uberclone.backend.service.SocketIoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Ride endpoints. Route-level authorization (ROLE_USER vs ROLE_CAPTAIN) is
 * enforced by {@link com.uberclone.backend.config.SecurityConfig}. AuthService
 * is used only to hydrate the full domain object from the security context.
 */
@Validated
@RestController
@RequestMapping("/rides")
public class RideController {

    private final RideService rideService;
    private final MapService mapService;
    private final AuthService authService;
    private final SocketIoService socketIoService;
    private final CaptainLocationService captainLocationService;

    public RideController(RideService rideService,
                          MapService mapService,
                          AuthService authService,
                          SocketIoService socketIoService,
                          CaptainLocationService captainLocationService) {
        this.rideService = rideService;
        this.mapService = mapService;
        this.authService = authService;
        this.socketIoService = socketIoService;
        this.captainLocationService = captainLocationService;
    }

    @PostMapping("/create")
    @ResponseStatus(HttpStatus.CREATED)
    Ride createRide(@Valid @RequestBody CreateRideRequest request) {
        User user = authService.getCurrentUser();
        Ride ride = rideService.createRide(user, request);
        Ride rideWithUser = rideService.populate(ride, false);

        // Best-effort: notify nearby captains; fall back to all online if geocoding fails.
        try {
            Location pickupCoordinates = mapService.getAddressCoordinate(request.getPickup());
            captainLocationService.findCaptainsNear(pickupCoordinates, 2)
                    .forEach(captain -> socketIoService.sendMessageToSocketId(
                            captain.getSocketId(), "new-ride", rideWithUser));
        } catch (Exception e) {
            captainLocationService.findAllOnlineCaptains()
                    .forEach(captain -> socketIoService.sendMessageToSocketId(
                            captain.getSocketId(), "new-ride", rideWithUser));
        }

        return ride;
    }

    @GetMapping("/get-fare")
    Map<String, Integer> getFare(
            @RequestParam @Size(min = 3, message = "Invalid pickup address") String pickup,
            @RequestParam @Size(min = 3, message = "Invalid destination address") String destination) {
        return rideService.getFare(pickup, destination);
    }

    @PostMapping("/confirm")
    Ride confirmRide(@Valid @RequestBody RideIdRequest request) {
        Captain captain = authService.getCurrentCaptain();
        Ride ride = rideService.confirmRide(request.getRideId(), captain);
        if (ride.getUser() != null) {
            socketIoService.sendMessageToSocketId(ride.getUser().getSocketId(), "ride-confirmed", ride);
        }
        return ride;
    }

    @GetMapping("/start-ride")
    Ride startRide(@RequestParam String rideId,
                   @RequestParam @Size(min = 6, max = 6, message = "Invalid OTP") String otp) {
        Captain captain = authService.getCurrentCaptain();
        Ride ride = rideService.startRide(rideId, otp, captain);
        if (ride.getUser() != null) {
            socketIoService.sendMessageToSocketId(ride.getUser().getSocketId(), "ride-started", ride);
        }
        return ride;
    }

    @PostMapping("/end-ride")
    Ride endRide(@Valid @RequestBody RideIdRequest request) {
        Captain captain = authService.getCurrentCaptain();
        Ride ride = rideService.endRide(request.getRideId(), captain);
        if (ride.getUser() != null) {
            socketIoService.sendMessageToSocketId(ride.getUser().getSocketId(), "ride-ended", ride);
        }
        return ride;
    }

    @PostMapping("/rate")
    Ride rateRide(@Valid @RequestBody com.uberclone.backend.dto.RateRequest request) {
        User user = authService.getCurrentUser();
        return rideService.rateRide(request.getRideId(), request.getRating(), user);
    }

    @GetMapping("/user-history")
    List<Ride> getUserHistory() {
        User user = authService.getCurrentUser();
        return rideService.getUserRides(user);
    }

    @GetMapping("/captain-history")
    List<Ride> getCaptainHistory() {
        Captain captain = authService.getCurrentCaptain();
        return rideService.getCaptainRides(captain);
    }
}
