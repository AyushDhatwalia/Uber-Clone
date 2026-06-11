package com.uberclone.backend.service;

import com.corundumstudio.socketio.Configuration;
import com.corundumstudio.socketio.HandshakeData;
import com.corundumstudio.socketio.SocketIOClient;
import com.corundumstudio.socketio.SocketIOServer;
import com.uberclone.backend.application.service.CaptainLocationService;
import com.uberclone.backend.dto.AccessTokenClaims;
import com.uberclone.backend.dto.CaptainLocationRequest;
import com.uberclone.backend.exception.UnauthorizedException;
import com.uberclone.backend.model.Location;
import com.uberclone.backend.repository.CaptainRepository;
import com.uberclone.backend.repository.RideRepository;
import com.uberclone.backend.repository.UserRepository;
import com.uberclone.backend.model.Ride;
import com.uberclone.backend.security.AppRole;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Socket.IO service with:
 * <ul>
 *   <li><b>JWT authentication</b> – every connection is validated at handshake time via
 *       the {@code Authorization: Bearer <token>} header or the {@code token} query-param.
 *       Connections with missing / invalid tokens are rejected before they are accepted.</li>
 *   <li><b>O(1) client lookups</b> – a {@link ConcurrentHashMap} keyed by session-ID UUID
 *       replaces the former {@code getAllClients().stream().filter()} linear scan.</li>
 *   <li><b>Disconnect listeners</b> – the socket ID is cleared from the database and removed
 *       from the in-memory map as soon as a client disconnects.</li>
 * </ul>
 */
@Service
public class SocketIoService {

    private static final Logger log = LoggerFactory.getLogger(SocketIoService.class);

    // ── O(1) lookup map: socketSessionId → SocketIOClient ─────────────────────
    private final ConcurrentHashMap<String, SocketIOClient> clientMap = new ConcurrentHashMap<>();

    private final UserRepository             userRepository;
    private final CaptainRepository          captainRepository;
    private final RideRepository             rideRepository;
    private final CaptainLocationService     captainLocationService;
    private final JwtService                 jwtService;
    private final String                     host;
    private final int                        port;
    private SocketIOServer                   server;

    public SocketIoService(UserRepository userRepository,
                           CaptainRepository captainRepository,
                           RideRepository rideRepository,
                           CaptainLocationService captainLocationService,
                           JwtService jwtService,
                           @Value("${app.socketio.host}") String host,
                           @Value("${app.socketio.port}") int port) {
        this.userRepository          = userRepository;
        this.captainRepository       = captainRepository;
        this.rideRepository          = rideRepository;
        this.captainLocationService  = captainLocationService;
        this.jwtService              = jwtService;
        this.host                    = host;
        this.port                    = port;
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────────

    @PostConstruct
    void start() {
        Configuration configuration = new Configuration();
        configuration.setHostname(host);
        configuration.setPort(port);
        configuration.setOrigin("*");

        // ── JWT authentication at handshake time ───────────────────────────────
        // Runs before the connection is fully established; returning false rejects it.
        configuration.setAuthorizationListener(this::authoriseHandshake);

        server = new SocketIOServer(configuration);

        registerConnectListener();
        registerDisconnectListener();
        registerUpdateLocationListener();

        server.start();
        log.info("Socket.IO server started on {}:{}", host, port);
    }

    @PreDestroy
    void stop() {
        if (server != null) {
            server.stop();
            log.info("Socket.IO server stopped");
        }
    }

    // ── Handshake authentication ───────────────────────────────────────────────

    /**
     * Extracts and validates the JWT from the handshake.
     * Token is accepted from:
     * <ol>
     *   <li>{@code Authorization: Bearer <token>} header</li>
     *   <li>{@code ?token=<token>} query parameter (convenient for browser WebSocket)</li>
     * </ol>
     * Validated claims are stored as a handshake attribute ({@code "claims"}) so that
     * subsequent event handlers can read the identity without re-parsing the JWT.
     */
    private boolean authoriseHandshake(HandshakeData data) {
        try {
            String token = extractTokenFromHandshake(data);
            AccessTokenClaims claims = jwtService.parseAccessToken(token);
            // Stash validated claims for event handlers to read via client.get("claims")
            data.getSingleUrlParam("token"); // ensure params are loaded
            // Store claims in a thread-safe way via the URL params map key (netty attribute)
            // We encode as strings so the plain HandshakeData API can carry them forward.
            data.getHttpHeaders().set("X-Socket-Subject", claims.subjectId());
            data.getHttpHeaders().set("X-Socket-Role",    claims.role().name());
            log.debug("Socket handshake authorised – subject='{}' role='{}'",
                      claims.subjectId(), claims.role());
            return true;
        } catch (UnauthorizedException | IllegalArgumentException ex) {
            log.warn("Socket handshake rejected – {}", ex.getMessage());
            return false;
        }
    }

    /** Checks {@code Authorization} header first, then the {@code token} query param. */
    private String extractTokenFromHandshake(HandshakeData data) {
        String header = data.getHttpHeaders().get("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        String param = data.getSingleUrlParam("token");
        if (param != null && !param.isBlank()) {
            return param.trim();
        }
        throw new UnauthorizedException("No JWT provided in handshake");
    }

    // ── Connection listener ────────────────────────────────────────────────────

    /**
     * On connect: registers the client in the O(1) map and persists the socket ID
     * to the appropriate DB entity (user or captain) based on the JWT role.
     */
    private void registerConnectListener() {
        server.addConnectListener(client -> {
            String sessionId = client.getSessionId().toString();
            clientMap.put(sessionId, client);

            HandshakeData hs       = client.getHandshakeData();
            String        subjectId = hs.getHttpHeaders().get("X-Socket-Subject");
            String        roleStr   = hs.getHttpHeaders().get("X-Socket-Role");

            if (subjectId == null || roleStr == null) {
                // Should never happen — authoriseHandshake already validated the token.
                log.warn("Connected client {} missing identity headers – disconnecting", sessionId);
                client.disconnect();
                return;
            }

            try {
                AppRole role = AppRole.valueOf(roleStr);
                persistSocketId(subjectId, role, sessionId);
                log.info("Socket connected – sessionId='{}' subject='{}' role='{}'",
                         sessionId, subjectId, role);
            } catch (IllegalArgumentException ex) {
                log.warn("Unknown role '{}' for socket {} – disconnecting", roleStr, sessionId);
                client.disconnect();
            }
        });
    }

    // ── Disconnect listener ────────────────────────────────────────────────────

    /**
     * On disconnect: removes the client from the O(1) map and clears the socket ID
     * from the database so stale IDs are never used for event delivery.
     */
    private void registerDisconnectListener() {
        server.addDisconnectListener(client -> {
            String sessionId = client.getSessionId().toString();
            clientMap.remove(sessionId);

            HandshakeData hs        = client.getHandshakeData();
            String        subjectId = hs.getHttpHeaders().get("X-Socket-Subject");
            String        roleStr   = hs.getHttpHeaders().get("X-Socket-Role");

            if (subjectId != null && roleStr != null) {
                try {
                    AppRole role = AppRole.valueOf(roleStr);
                    clearSocketId(subjectId, role);
                    log.info("Socket disconnected – sessionId='{}' subject='{}' role='{}'",
                             sessionId, subjectId, role);
                } catch (IllegalArgumentException ex) {
                    log.warn("Unknown role '{}' on disconnect for session {}", roleStr, sessionId);
                }
            }
        });
    }

    // ── Captain location update ────────────────────────────────────────────────

    /**
     * Handles real-time captain location updates.
     * The captain identity comes from the JWT stored in the handshake — clients
     * no longer send a {@code userId} field in the event payload.
     */
    private void registerUpdateLocationListener() {
        server.addEventListener("update-location-captain", CaptainLocationRequest.class,
                (client, data, ackSender) -> {
                    // Identity from the authenticated handshake — not from the payload
                    String captainId = client.getHandshakeData()
                                             .getHttpHeaders()
                                             .get("X-Socket-Subject");

                    Location location = data.getLocation();
                    if (location == null || location.getLtd() == null || location.getLng() == null) {
                        client.sendEvent("error", Map.of("message", "Invalid location data"));
                        return;
                    }

                    captainLocationService.updateCaptainLocation(captainId, location);

                    // Forward location to the user if there is an active ride
                    List<Ride> rides = rideRepository.findByCaptainIdOrderByIdDesc(captainId);
                    rides.stream()
                         .filter(r -> "accepted".equals(r.getStatus()) || "ongoing".equals(r.getStatus()))
                         .findFirst()
                         .ifPresent(ride -> {
                             if (ride.getUser() != null && ride.getUser().getSocketId() != null) {
                                 sendMessageToSocketId(ride.getUser().getSocketId(),
                                                       "captain-location-update", location);
                             }
                         });
                });
    }

    // ── Public API ─────────────────────────────────────────────────────────────

    /**
     * Sends an event to a specific socket client identified by its session ID.
     * Uses the O(1) {@link ConcurrentHashMap} instead of iterating all clients.
     *
     * @param socketId the session-ID string stored in the User / Captain entity
     * @param event    the event name
     * @param data     the payload (will be serialised to JSON)
     */
    public void sendMessageToSocketId(String socketId, String event, Object data) {
        if (socketId == null || server == null) {
            return;
        }
        SocketIOClient client = clientMap.get(socketId);
        if (client != null && client.isChannelOpen()) {
            client.sendEvent(event, data);
        } else {
            log.debug("sendMessageToSocketId – no active client for socketId='{}'", socketId);
        }
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    /** Persists the socket session ID to the correct DB row based on the JWT role. */
    private void persistSocketId(String subjectId, AppRole role, String sessionId) {
        if (role == AppRole.ROLE_USER) {
            userRepository.findById(subjectId).ifPresent(user -> {
                user.setSocketId(sessionId);
                userRepository.save(user);
            });
        } else if (role == AppRole.ROLE_CAPTAIN) {
            captainRepository.findById(subjectId).ifPresent(captain -> {
                captain.setSocketId(sessionId);
                captainRepository.save(captain);
            });
        }
    }

    /** Clears the socket session ID from the DB row when the client disconnects. */
    private void clearSocketId(String subjectId, AppRole role) {
        if (role == AppRole.ROLE_USER) {
            userRepository.findById(subjectId).ifPresent(user -> {
                user.setSocketId(null);
                userRepository.save(user);
            });
        } else if (role == AppRole.ROLE_CAPTAIN) {
            captainRepository.findById(subjectId).ifPresent(captain -> {
                captain.setSocketId(null);
                captainRepository.save(captain);
            });
        }
    }
}
