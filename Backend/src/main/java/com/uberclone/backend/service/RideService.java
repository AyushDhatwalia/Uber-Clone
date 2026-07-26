package com.uberclone.backend.service;

import com.uberclone.backend.dto.CreateRideRequest;
import com.uberclone.backend.dto.RideDto;
import com.uberclone.backend.model.Captain;
import com.uberclone.backend.model.Ride;
import com.uberclone.backend.model.User;
import com.uberclone.backend.repository.CaptainRepository;
import com.uberclone.backend.repository.RideRepository;
import com.uberclone.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class RideService {
    private final RideRepository rideRepository;
    private final UserRepository userRepository;
    private final CaptainRepository captainRepository;
    private final MapService mapService;
    private final SecureRandom secureRandom = new SecureRandom();

    public RideService(RideRepository rideRepository,
                       UserRepository userRepository,
                       CaptainRepository captainRepository,
                       MapService mapService) {
        this.rideRepository = rideRepository;
        this.userRepository = userRepository;
        this.captainRepository = captainRepository;
        this.mapService = mapService;
    }

    public Map<String, Integer> getFare(String pickup, String destination) {
        try {
            Map<String, Object> distanceTime = mapService.getDistanceTime(pickup, destination);
            Map<String, Object> distance = castMap(distanceTime.get("distance"));
            Map<String, Object> duration = castMap(distanceTime.get("duration"));
            double meters = asDouble(distance.get("value"));
            double seconds = asDouble(duration.get("value"));
            return Map.of(
                    "auto", fare(30, 10, 2, meters, seconds),
                    "car", fare(50, 15, 3, meters, seconds),
                    "moto", fare(20, 8, 1.5, meters, seconds)
            );
        } catch (Exception e) {
            // Fallback flat fares when Maps API is unavailable
            return Map.of("auto", 80, "car", 150, "moto", 50);
        }
    }

    public RideDto createRide(User user, CreateRideRequest request) {
        Ride ride = new Ride();
        ride.setUserId(user.getId());
        ride.setPickup(request.getPickup());
        ride.setDestination(request.getDestination());

        int rideFare = 100;
        try {
            Map<String, Object> distanceTime = mapService.getDistanceTime(request.getPickup(), request.getDestination());

            if (distanceTime.containsKey("originLat")) {
                ride.setPickupLat((Double) distanceTime.get("originLat"));
                ride.setPickupLng((Double) distanceTime.get("originLng"));
                ride.setDestLat((Double) distanceTime.get("destLat"));
                ride.setDestLng((Double) distanceTime.get("destLng"));
            }

            Map<String, Object> distance = castMap(distanceTime.get("distance"));
            Map<String, Object> duration = castMap(distanceTime.get("duration"));
            double meters = asDouble(distance.get("value"));
            double seconds = asDouble(duration.get("value"));

            if ("auto".equals(request.getVehicleType())) {
                rideFare = fare(30, 10, 2, meters, seconds);
            } else if ("moto".equals(request.getVehicleType())) {
                rideFare = fare(20, 8, 1.5, meters, seconds);
            } else {
                rideFare = fare(50, 15, 3, meters, seconds);
            }
        } catch (Exception e) {
            if ("auto".equals(request.getVehicleType())) rideFare = 80;
            else if ("moto".equals(request.getVehicleType())) rideFare = 50;
            else rideFare = 150;
        }

        ride.setFare(rideFare);
        ride.setOtp(generateOtp());
        Ride saved = rideRepository.save(ride);

        // Single-query DTO fetch — user joined in the same SELECT
        return rideRepository.findRideDtoByIdWithCaptain(saved.getId(), null)
                .or(() -> rideRepository.findRideDtoByIdNoCaptain(saved.getId(), null))
                .orElseThrow(() -> new RuntimeException("Ride not found after save"));
    }

    @Transactional
    public RideDto confirmRide(String rideId, Captain captain) {
        int updated = rideRepository.acceptRide(rideId, captain.getId());
        if (updated == 0) {
            throw new IllegalStateException("Ride already accepted or not found");
        }
        // OTP is included so the captain can display it
        return rideRepository.findRideDtoByIdWithCaptain(rideId, null)
                .or(() -> rideRepository.findRideDtoByIdNoCaptain(rideId, null))
                .map(dto -> withOtp(rideId, dto))
                .orElseThrow(() -> new RuntimeException("Ride not found"));
    }

    public RideDto startRide(String rideId, String otp) {
        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new RuntimeException("Ride not found"));
        if (!"accepted".equals(ride.getStatus())) {
            throw new RuntimeException("Ride not accepted");
        }
        if (!ride.getOtp().equals(otp)) {
            throw new RuntimeException("Invalid OTP");
        }
        ride.setStatus("ongoing");
        rideRepository.save(ride);

        return rideRepository.findRideDtoByIdWithCaptain(rideId, null)
                .or(() -> rideRepository.findRideDtoByIdNoCaptain(rideId, null))
                .orElseThrow(() -> new RuntimeException("Ride not found"));
    }

    public RideDto endRide(String rideId, Captain captain) {
        Ride ride = rideRepository.findByIdAndCaptainId(rideId, captain.getId())
                .orElseThrow(() -> new RuntimeException("Ride not found"));
        if (!"ongoing".equals(ride.getStatus())) {
            throw new RuntimeException("Ride not ongoing");
        }
        ride.setStatus("completed");
        rideRepository.save(ride);

        captain.setRidesCompleted(captain.getRidesCompleted() + 1);
        captain.setTotalEarnings(captain.getTotalEarnings() + ride.getFare());
        captainRepository.save(captain);

        return rideRepository.findRideDtoByIdWithCaptain(rideId, null)
                .or(() -> rideRepository.findRideDtoByIdNoCaptain(rideId, null))
                .orElseThrow(() -> new RuntimeException("Ride not found"));
    }

    public RideDto rateRide(String rideId, int rating, User user) {
        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new RuntimeException("Ride not found"));

        if (!ride.getUserId().equals(user.getId())) {
            throw new RuntimeException("Unauthorized");
        }
        if (!"completed".equals(ride.getStatus())) {
            throw new RuntimeException("Ride must be completed to rate");
        }

        Captain captain = captainRepository.findById(ride.getCaptainId())
                .orElseThrow(() -> new RuntimeException("Captain not found"));

        int totalRides = captain.getRidesCompleted();
        // ridesCompleted was already incremented in endRide, so:
        // new average = (old_average * (totalRides - 1) + new_rating) / totalRides
        if (totalRides > 0) {
            double currentAverage = captain.getRating() != null ? captain.getRating() : 5.0;
            double oldTotalPoints = currentAverage * (totalRides - 1);
            double newAverage = (oldTotalPoints + rating) / totalRides;
            newAverage = Math.round(newAverage * 10.0) / 10.0;
            captain.setRating(newAverage);
        } else {
            captain.setRating((double) rating);
        }
        captainRepository.save(captain);

        return rideRepository.findRideDtoByIdWithCaptain(rideId, null)
                .or(() -> rideRepository.findRideDtoByIdNoCaptain(rideId, null))
                .orElseThrow(() -> new RuntimeException("Ride not found"));
    }

    public List<RideDto> getUserRides(User user) {
        // Hibernate HQL does not support `new` inside CASE WHEN, so we run
        // two queries (with captain / without captain) and merge the results.
        List<RideDto> result = new ArrayList<>();
        result.addAll(rideRepository.findRideDtosByUserIdWithCaptain(user.getId()));
        result.addAll(rideRepository.findRideDtosByUserIdNoCaptain(user.getId()));
        result.sort(Comparator.comparing(RideDto::id).reversed());
        return result;
    }

    public List<RideDto> getCaptainRides(Captain captain) {
        // Single query — user + captain fetched via JOIN
        return rideRepository.findRideDtosByCaptainId(captain.getId());
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    /**
     * Returns a copy of the DTO with the OTP set from the raw Ride row.
     * Only called when the captain needs to see the OTP (confirmRide).
     */
    private RideDto withOtp(String rideId, RideDto dto) {
        String otp = rideRepository.findById(rideId).map(Ride::getOtp).orElse(null);
        return new RideDto(
                dto.id(), dto.pickup(), dto.destination(), dto.fare(), dto.status(),
                dto.duration(), dto.distance(), dto.paymentID(), dto.orderId(), dto.signature(),
                otp,
                dto.pickupLat(), dto.pickupLng(), dto.destLat(), dto.destLng(),
                dto.user(), dto.captain()
        );
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }

    private double asDouble(Object value) {
        return ((Number) value).doubleValue();
    }

    private int fare(double base, double perKm, double perMinute, double meters, double seconds) {
        return (int) Math.round(base + (meters / 1000 * perKm) + (seconds / 60 * perMinute));
    }

    private String generateOtp() {
        return String.valueOf(secureRandom.nextInt(900000) + 100000);
    }
}
