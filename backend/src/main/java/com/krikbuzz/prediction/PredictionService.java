package com.krikbuzz.prediction;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.live.MatchHub;
import com.krikbuzz.match.Ball;
import com.krikbuzz.match.LiveMatchService;
import com.krikbuzz.match.Scorecard.Over;
import com.krikbuzz.match.Scorecard.Score;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class PredictionService {
    private static final Logger log = LoggerFactory.getLogger(PredictionService.class);

    public record Prediction(int gameNo, int innings, int over, String bucket, Integer points) {}

    public record Row(int rank, int userId, String name, int points, int predictions, int exact) {}

    private final JdbcTemplate db;
    private final LiveMatchService live;
    private final MatchHub hub;
    private final ObjectMapper json;

    public PredictionService(JdbcTemplate db, LiveMatchService live, MatchHub hub, ObjectMapper json) {
        this.db = db;
        this.live = live;
        this.hub = hub;
        this.json = json;
        live.onBall(this::bowled);
    }

    /**
     * One prediction per fan per over, only for an over that has not started.
     * Three things stop cheating: the open-over check, the bowling lock, and the
     * database's UNIQUE rule (which also stops two clicks at the same moment).
     */
    public Prediction predict(int userId, String matchId, Integer innings, Integer over, String bucket) {
        live.find(matchId);
        if (bucket == null || !Buckets.ALL.contains(bucket)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "bucket must be 0-5, 6-10 or 11+");
        }
        int overs = live.oversPerInnings(matchId);
        if (innings == null || innings < 1 || innings > 2 || over == null || over < 1 || over > overs) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "innings must be 1 or 2, and over 1 to " + overs);
        }
        return live.withBowlingPaused(() -> {
            Over open = live.openOver(matchId);
            boolean started = innings < open.innings() || (innings == open.innings() && over < open.over());
            if (started) {
                throw new ApiException(HttpStatus.LOCKED, "Predictions for this over are locked");
            }
            List<Integer> saved = db.queryForList("""
                    INSERT INTO predictions (user_id, match_id, game_no, innings, over, bucket)
                    SELECT ?, ?, ?, ?, ?, ?
                    WHERE NOT EXISTS (SELECT 1 FROM balls WHERE match_id = ? AND game_no = ?
                                      AND (innings > ? OR (innings = ? AND over >= ?)))
                    ON CONFLICT DO NOTHING
                    RETURNING id""", Integer.class,
                    userId, matchId, open.gameNo(), innings, over, bucket,
                    matchId, open.gameNo(), innings, innings, over);
            if (saved.isEmpty()) {
                // Either the UNIQUE rule refused a second prediction, or the over started.
                Integer mine = db.queryForObject("""
                        SELECT count(*) FROM predictions WHERE user_id = ? AND match_id = ?
                        AND game_no = ? AND innings = ? AND over = ?""", Integer.class,
                        userId, matchId, open.gameNo(), innings, over);
                if (mine != null && mine > 0) {
                    throw new ApiException(HttpStatus.CONFLICT, "You already predicted this over");
                }
                throw new ApiException(HttpStatus.LOCKED, "Predictions for this over are locked");
            }
            return new Prediction(open.gameNo(), innings, over, bucket, null);
        });
    }

    public List<Prediction> mine(int userId, String matchId) {
        live.find(matchId);
        return db.query("""
                SELECT game_no, innings, over, bucket, points FROM predictions
                WHERE user_id = ? AND match_id = ? ORDER BY id DESC LIMIT 50""",
                (rs, i) -> new Prediction(rs.getInt("game_no"), rs.getInt("innings"), rs.getInt("over"),
                        rs.getString("bucket"), (Integer) rs.getObject("points")),
                userId, matchId);
    }

    /** Top 50 fans of this match. Ties share a rank. */
    public List<Row> leaderboard(String matchId) {
        live.find(matchId);
        return db.query("""
                SELECT RANK() OVER (ORDER BY COALESCE(SUM(p.points), 0) DESC) AS rank,
                       u.id, u.name, COALESCE(SUM(p.points), 0) AS points,
                       COUNT(p.points) AS predictions, COUNT(*) FILTER (WHERE p.points = 10) AS exact
                FROM predictions p JOIN users u ON u.id = p.user_id
                WHERE p.match_id = ?
                GROUP BY u.id, u.name
                ORDER BY points DESC, exact DESC, u.id
                LIMIT 50""",
                (rs, i) -> new Row(rs.getInt("rank"), rs.getInt("id"), rs.getString("name"),
                        rs.getInt("points"), rs.getInt("predictions"), rs.getInt("exact")),
                matchId);
    }

    /** Called after every ball. When an over ends, score it and push the new leaderboard. */
    private void bowled(String matchId, Ball ball, Score score, boolean overFinished) {
        if (!overFinished) return;
        try {
            Integer runs = db.queryForObject("""
                    SELECT COALESCE(SUM(runs_bat + extras), 0) FROM balls
                    WHERE match_id = ? AND game_no = ? AND innings = ? AND over = ?""", Integer.class,
                    matchId, ball.gameNo(), ball.innings(), ball.over());
            String actual = Buckets.of(runs);
            int scored = db.update("""
                    UPDATE predictions SET points = CASE
                        WHEN bucket = ? THEN 10
                        WHEN abs(array_position(ARRAY['0-5','6-10','11+'], bucket)
                               - array_position(ARRAY['0-5','6-10','11+'], ?)) = 1 THEN 3
                        ELSE 0 END
                    WHERE match_id = ? AND game_no = ? AND innings = ? AND over = ? AND points IS NULL""",
                    actual, actual, matchId, ball.gameNo(), ball.innings(), ball.over());
            if (scored > 0) {
                hub.broadcastInfo(matchId, json.writeValueAsString(Map.of(
                        "type", "leaderboard",
                        "scoredOver", new Over(ball.gameNo(), ball.innings(), ball.over()),
                        "runs", runs,
                        "bucket", actual,
                        "leaderboard", leaderboard(matchId))));
            }
        } catch (Exception e) {
            // Never stop the match because scoring failed
            log.error("Could not score over {}.{} of game {}", ball.innings(), ball.over(), ball.gameNo(), e);
        }
    }
}
