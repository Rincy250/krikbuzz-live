package com.krikbuzz.prediction;

import com.krikbuzz.auth.User;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.prediction.PredictionService.Prediction;
import com.krikbuzz.prediction.PredictionService.Row;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches/{id}")
public class PredictionController {
    private final PredictionService predictions;

    public PredictionController(PredictionService predictions) {
        this.predictions = predictions;
    }

    public record PredictionRequest(Integer innings, Integer over, String bucket) {}

    /** Logged-in fans only (SecurityConfig makes every other POST need a token). */
    @PostMapping("/predictions")
    @ResponseStatus(HttpStatus.CREATED)
    public Prediction predict(@PathVariable("id") String matchId, @AuthenticationPrincipal User user,
                              @RequestBody PredictionRequest request) {
        return predictions.predict(user.getId(), matchId, request.innings(), request.over(), request.bucket());
    }

    /** Your own predictions and their points. */
    @GetMapping("/predictions")
    public Map<String, List<Prediction>> mine(@PathVariable("id") String matchId,
                                              @AuthenticationPrincipal User user) {
        if (user == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "Please log in");
        return Map.of("predictions", predictions.mine(user.getId(), matchId));
    }

    @GetMapping("/leaderboard")
    public Map<String, List<Row>> leaderboard(@PathVariable("id") String matchId) {
        return Map.of("leaderboard", predictions.leaderboard(matchId));
    }
}
