package com.krikbuzz.match;

import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.Scorecard.MatchDetail;
import com.krikbuzz.match.Scorecard.MatchView;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches")
public class MatchController {
    private static final int PAGE = 5000;
    private final LiveMatchService live;

    public MatchController(LiveMatchService live) {
        this.live = live;
    }

    public record SimulateRequest(Integer balls) {}

    @GetMapping
    public Map<String, List<MatchView>> all() {
        return Map.of("matches", live.all());
    }

    /** The score plus the full batting and bowling cards. */
    @GetMapping("/{id}")
    public MatchDetail one(@PathVariable("id") String id) {
        return live.detail(id);
    }

    /** Every ball after seq, oldest first. If hasMore is true, ask again from the last seq you got. */
    @GetMapping("/{id}/balls")
    public Map<String, Object> balls(@PathVariable("id") String id,
                                     @RequestParam(name = "since", defaultValue = "0") int since) {
        List<Ball> found = live.ballsAfter(id, since, PAGE);
        return Map.of("balls", found, "hasMore", found.size() == PAGE);
    }

    /** Admin only (see SecurityConfig). Bowls 1 to 36 balls right now. */
    @PostMapping("/{id}/simulate")
    public Map<String, List<Ball>> simulate(@PathVariable("id") String id,
                                            @RequestBody(required = false) SimulateRequest request) {
        int count = request == null || request.balls() == null ? 1 : request.balls();
        if (count < 1 || count > 36) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "balls must be 1 to 36");
        }
        return Map.of("balls", live.bowlMany(id, count));
    }
}
