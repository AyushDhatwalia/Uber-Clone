package com.uberclone.backend.service;

import com.corundumstudio.socketio.AuthorizationResult;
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

@Service
public class SocketIoService {

    private static final Logger log = LoggerFactory.getLogger(SocketIoService.class);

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
        configuration.setAllowHeaders("*");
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

    private AuthorizationResult authoriseHandshake(HandshakeData data) {
        try {
            String token = extractTokenFromHandshake(data);
            AccessTokenClaims claims = jwtService.parseAccessToken(token);
            data.getSingleUrlParam("token");
            data.getHttpHeaders().set("X-Socket-Subject", claims.subjectId());
            data.getHttpHeaders().set("X-Socket-Role",    claims.role().name());
            log.debug("Socket handshake authorised – subject='{}' role='{}'",
                      claims.subjectId(), claims.role());
            return AuthorizationResult.SUCCESSFUL_AUTHORIZATION;
        } catch (UnauthorizedException | IllegalArgumentException ex) {
            log.warn("Socket handshake rejected – {}", ex.getMessage());
            return AuthorizationResult.FAILED_AUTHORIZATION;
        }
    }

    private String extractTokenFromHandshake(HandshakeData data) {
        String header = data.getHttpHeaders().get("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        String param = data.getSingleUrlParam("token");
        if (param != null && !param.isBlank()) {
            return param;
        }
        throw new UnauthorizedException("No JWT provided in handshake");
    }

    // ── Connection listener ────────────────────────────────────────────────────

    private void registerConnectListener() {
        server.addConnectListener(client -> {
            String sessionId = client.getSessionId().toString();
            clientMap.put(sessionId, client);

            HandshakeData hs       = client.getHandshakeData();
            String subjectId = hs.getHttpHeaders().get("X-Socket-Subject");
            String roleStr   = hs.getHttpHeaders().get("X-Socket-Role");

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
                             // Look up the user's socketId directly — no populate() needed
                             userRepository.findById(ride.getUserId()).ifPresent(user -> {
                                 if (user.getSocketId() != null) {
                                     sendMessageToSocketId(user.getSocketId(),
                                                           "captain-location-update", location);
                                 }
                             });
                         });
                });
    }

    // ── Public API ─────────────────────────────────────────────────────────────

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
