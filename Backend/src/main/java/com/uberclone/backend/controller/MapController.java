package com.uberclone.backend.controller;

import com.uberclone.backend.model.Location;
import com.uberclone.backend.service.MapService;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Map endpoints — all require ROLE_USER, enforced globally by
 * {@link com.uberclone.backend.config.SecurityConfig}. No per-method auth
 * check needed; AuthService injection has been removed.
 */
@Validated
@RestController
@RequestMapping("/maps")
public class MapController {

    private final MapService mapService;

    public MapController(MapService mapService) {
        this.mapService = mapService;
    }

    @GetMapping("/get-coordinates")
    Location getCoordinates(@RequestParam @Size(min = 3) String address) {
        return mapService.getAddressCoordinate(address);
    }

    @GetMapping("/get-distance-time")
    Map<String, Object> getDistanceTime(@RequestParam @Size(min = 3) String origin,
                                        @RequestParam @Size(min = 3) String destination) {
        return mapService.getDistanceTime(origin, destination);
    }

    @GetMapping("/get-suggestions")
    List<String> getSuggestions(@RequestParam @Size(min = 3) String input) {
        return mapService.getAutoCompleteSuggestions(input);
    }
}
