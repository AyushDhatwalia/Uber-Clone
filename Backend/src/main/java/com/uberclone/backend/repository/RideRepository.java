package com.uberclone.backend.repository;

import com.uberclone.backend.dto.RideDto;
import com.uberclone.backend.model.Ride;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface RideRepository extends JpaRepository<Ride, String> {

    Optional<Ride> findByIdAndCaptainId(String id, String captainId);

    List<Ride> findByUserIdOrderByIdDesc(String userId);

    List<Ride> findByCaptainIdOrderByIdDesc(String captainId);

    @Modifying
    @Query("""
        UPDATE Ride r
        SET r.status = 'accepted',
            r.captainId = :captainId
        WHERE r.id = :rideId
          AND r.status = 'pending'
        """)
    int acceptRide(@Param("rideId") String rideId, @Param("captainId") String captainId);

    // ── Single-query DTO projections (no populate / N+1) ──────────────────
    // Note: Hibernate HQL does not support `new` inside CASE WHEN, so rides
    // with and without a captain are fetched via two separate queries and
    // merged in the service layer.

    @Query("""
        SELECT new com.uberclone.backend.dto.RideDto(
            r.id, r.pickup, r.destination, r.fare, r.status,
            r.duration, r.distance, r.paymentID, r.orderId, r.signature,
            NULL,
            r.pickupLat, r.pickupLng, r.destLat, r.destLng,
            new com.uberclone.backend.dto.RideDto$UserSummary(
                u.id, u.fullname.firstname, u.fullname.lastname, u.email, u.socketId
            ),
            new com.uberclone.backend.dto.RideDto$CaptainSummary(
                c.id, c.fullname.firstname, c.fullname.lastname, c.email, c.socketId,
                c.status, c.rating, c.ridesCompleted, c.totalEarnings,
                c.vehicle.color, c.vehicle.plate, c.vehicle.capacity, c.vehicle.vehicleType
            )
        )
        FROM Ride r
        JOIN User u ON u.id = r.userId
        JOIN Captain c ON c.id = r.captainId
        WHERE r.userId = :userId
        ORDER BY r.id DESC
        """)
    List<RideDto> findRideDtosByUserIdWithCaptain(@Param("userId") String userId);

    @Query("""
        SELECT new com.uberclone.backend.dto.RideDto(
            r.id, r.pickup, r.destination, r.fare, r.status,
            r.duration, r.distance, r.paymentID, r.orderId, r.signature,
            NULL,
            r.pickupLat, r.pickupLng, r.destLat, r.destLng,
            new com.uberclone.backend.dto.RideDto$UserSummary(
                u.id, u.fullname.firstname, u.fullname.lastname, u.email, u.socketId
            ),
            NULL
        )
        FROM Ride r
        JOIN User u ON u.id = r.userId
        WHERE r.userId = :userId
          AND r.captainId IS NULL
        ORDER BY r.id DESC
        """)
    List<RideDto> findRideDtosByUserIdNoCaptain(@Param("userId") String userId);

    @Query("""
        SELECT new com.uberclone.backend.dto.RideDto(
            r.id, r.pickup, r.destination, r.fare, r.status,
            r.duration, r.distance, r.paymentID, r.orderId, r.signature,
            NULL,
            r.pickupLat, r.pickupLng, r.destLat, r.destLng,
            new com.uberclone.backend.dto.RideDto$UserSummary(
                u.id, u.fullname.firstname, u.fullname.lastname, u.email, u.socketId
            ),
            new com.uberclone.backend.dto.RideDto$CaptainSummary(
                c.id, c.fullname.firstname, c.fullname.lastname, c.email, c.socketId,
                c.status, c.rating, c.ridesCompleted, c.totalEarnings,
                c.vehicle.color, c.vehicle.plate, c.vehicle.capacity, c.vehicle.vehicleType
            )
        )
        FROM Ride r
        JOIN User u ON u.id = r.userId
        JOIN Captain c ON c.id = r.captainId
        WHERE r.captainId = :captainId
        ORDER BY r.id DESC
        """)
    List<RideDto> findRideDtosByCaptainId(@Param("captainId") String captainId);

    @Query("""
        SELECT new com.uberclone.backend.dto.RideDto(
            r.id, r.pickup, r.destination, r.fare, r.status,
            r.duration, r.distance, r.paymentID, r.orderId, r.signature,
            :includeOtp,
            r.pickupLat, r.pickupLng, r.destLat, r.destLng,
            new com.uberclone.backend.dto.RideDto$UserSummary(
                u.id, u.fullname.firstname, u.fullname.lastname, u.email, u.socketId
            ),
            new com.uberclone.backend.dto.RideDto$CaptainSummary(
                c.id, c.fullname.firstname, c.fullname.lastname, c.email, c.socketId,
                c.status, c.rating, c.ridesCompleted, c.totalEarnings,
                c.vehicle.color, c.vehicle.plate, c.vehicle.capacity, c.vehicle.vehicleType
            )
        )
        FROM Ride r
        JOIN User u ON u.id = r.userId
        JOIN Captain c ON c.id = r.captainId
        WHERE r.id = :rideId
        """)
    Optional<RideDto> findRideDtoByIdWithCaptain(@Param("rideId") String rideId,
                                                  @Param("includeOtp") String includeOtp);

    @Query("""
        SELECT new com.uberclone.backend.dto.RideDto(
            r.id, r.pickup, r.destination, r.fare, r.status,
            r.duration, r.distance, r.paymentID, r.orderId, r.signature,
            :includeOtp,
            r.pickupLat, r.pickupLng, r.destLat, r.destLng,
            new com.uberclone.backend.dto.RideDto$UserSummary(
                u.id, u.fullname.firstname, u.fullname.lastname, u.email, u.socketId
            ),
            NULL
        )
        FROM Ride r
        JOIN User u ON u.id = r.userId
        WHERE r.id = :rideId
          AND r.captainId IS NULL
        """)
    Optional<RideDto> findRideDtoByIdNoCaptain(@Param("rideId") String rideId,
                                               @Param("includeOtp") String includeOtp);
}
