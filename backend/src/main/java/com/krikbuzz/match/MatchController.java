package com.krikbuzz.match;

import com.krikbuzz.common.ApiException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches")
public class MatchController {
    private final MatchRepository matches;

    public MatchController(MatchRepository matches) {
        this.matches = matches;
    }

    @GetMapping
    public Map<String, List<CricketMatch>> all() {
        return Map.of("matches", matches.findAll());
    }

    // SecurityConfig already allows only admins here. The simulator arrives in Step 2.
    @PostMapping("/{id}/simulate")
    public void simulate(@PathVariable("id") String id) {
        throw new ApiException(HttpStatus.NOT_IMPLEMENTED, "Simulator not built yet");
    }
}
