package com.uberclone.backend.controller;

import com.uberclone.backend.application.service.CaptainLocationService;
import com.uberclone.backend.dto.CreateRideRequest;
import com.uberclone.backend.dto.RateRequest;
import com.uberclone.backend.dto.RideDto;
import com.uberclone.backend.dto.RideIdRequest;
import com.uberclone.backend.model.Captain;
import com.uberclone.backend.model.Location;
import com.uberclone.backend.model.User;
import com.uberclone.backend.ratelimit.TokenBucketRateLimiter;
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

@Validated
@RestController
@RequestMapping("/rides")
public class RideController {
    private final RideService rideService;
    private final MapService mapService;
    private final AuthService authService;
    private final SocketIoService socketIoService;
    private final CaptainLocationService captainLocationService;
    private final TokenBucketRateLimiter rateLimiter;

    public RideController(RideService rideService,
                          MapService mapService,
                          AuthService authService,
                          SocketIoService socketIoService,
                          CaptainLocationService captainLocationService,
                          TokenBucketRateLimiter rateLimiter) {
        this.rideService = rideService;
        this.mapService = mapService;
        this.authService = authService;
        this.socketIoService = socketIoService;
        this.captainLocationService = captainLocationService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/create")
    @ResponseStatus(HttpStatus.CREATED)
    RideDto createRide(@Valid @RequestBody CreateRideRequest request) {
        User user = authService.getCurrentUser();

        // ── Token-bucket rate limiting ────────────────────────────────────────
        // Throws RateLimitException (→ HTTP 429) if the user's bucket is empty.
        rateLimiter.consume(user.getId());

        RideDto ride = rideService.createRide(user, request);

        // Best-effort: notify nearby captains; fall back to all online if geocoding fails.
        if (ride.pickupLat() != null && ride.pickupLng() != null) {
            Location pickupCoordinates = new Location(ride.pickupLat(), ride.pickupLng());
            captainLocationService.findCaptainsNear(pickupCoordinates, 2).forEach(captain ->
                    socketIoService.sendMessageToSocketId(captain.getSocketId(), "new-ride", ride));
        } else {
            captainLocationService.findAllOnlineCaptains().forEach(captain ->
                    socketIoService.sendMessageToSocketId(captain.getSocketId(), "new-ride", ride));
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
    RideDto confirmRide(@Valid @RequestBody RideIdRequest request) {
        Captain captain = authService.getCurrentCaptain();
        RideDto ride = rideService.confirmRide(request.getRideId(), captain);
        if (ride.user() != null) {
            socketIoService.sendMessageToSocketId(ride.user().socketId(), "ride-confirmed", ride);
        }
        return ride;
    }

    @GetMapping("/start-ride")
    RideDto startRide(@RequestParam String rideId,
                      @RequestParam @Size(min = 6, max = 6, message = "Invalid OTP") String otp) {
        Captain captain = authService.getCurrentCaptain();
        RideDto ride = rideService.startRide(rideId, otp);
        if (ride.user() != null) {
            socketIoService.sendMessageToSocketId(ride.user().socketId(), "ride-started", ride);
        }
        return ride;
    }

    @PostMapping("/end-ride")
    RideDto endRide(@Valid @RequestBody RideIdRequest request) {
        Captain captain = authService.getCurrentCaptain();
        RideDto ride = rideService.endRide(request.getRideId(), captain);
        if (ride.user() != null) {
            socketIoService.sendMessageToSocketId(ride.user().socketId(), "ride-ended", ride);
        }
        return ride;
    }

    @PostMapping("/rate")
    RideDto rateRide(@Valid @RequestBody RateRequest request) {
        User user = authService.getCurrentUser();
        return rideService.rateRide(request.getRideId(), request.getRating(), user);
    }

    @GetMapping("/user-history")
    List<RideDto> getUserHistory() {
        User user = authService.getCurrentUser();
        return rideService.getUserRides(user);
    }

    @GetMapping("/captain-history")
    List<RideDto> getCaptainHistory() {
        Captain captain = authService.getCurrentCaptain();
        return rideService.getCaptainRides(captain);
    }
}
