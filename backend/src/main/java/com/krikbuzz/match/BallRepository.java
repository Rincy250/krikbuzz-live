package com.krikbuzz.match;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Plain SQL here, because balls are only ever added and read in order. */
@Repository
public class BallRepository {
    private static final RowMapper<Ball> ROW = (rs, i) -> new Ball(
            rs.getInt("seq"), rs.getInt("game_no"), rs.getInt("innings"), rs.getInt("over"),
            rs.getInt("ball_in_over"), rs.getString("batting_team"), rs.getString("batter"),
            rs.getString("bowler"), rs.getInt("runs_bat"), rs.getInt("extras"), rs.getString("extra_type"),
            rs.getBoolean("is_legal"), rs.getString("wicket_type"), rs.getString("player_out"),
            rs.getString("commentary"));

    private final JdbcTemplate db;

    public BallRepository(JdbcTemplate db) {
        this.db = db;
    }

    /** Returns false if another server already saved a ball with this seq. */
    public boolean save(String matchId, Ball b) {
        return db.update("""
                INSERT INTO balls (match_id, seq, game_no, innings, over, ball_in_over, batting_team, batter,
                                   bowler, runs_bat, extras, extra_type, is_legal, wicket_type, player_out)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (match_id, seq) DO NOTHING""",
                matchId, b.seq(), b.gameNo(), b.innings(), b.over(), b.ballInOver(), b.battingTeam(), b.batter(),
                b.bowler(), b.runsBat(), b.extras(), b.extraType(), b.legal(), b.wicketType(), b.playerOut()) == 1;
    }

    public List<Ball> after(String matchId, int seq, int limit) {
        return db.query("SELECT * FROM balls WHERE match_id = ? AND seq > ? ORDER BY seq LIMIT ?",
                ROW, matchId, seq, limit);
    }

    /** Balls with no commentary yet, oldest first. */
    public List<Ball> withoutCommentary(String matchId, int fromSeq, int toSeq, int limit) {
        return db.query("""
                SELECT * FROM balls WHERE match_id = ? AND commentary IS NULL AND seq > ? AND seq <= ?
                ORDER BY seq LIMIT ?""", ROW, matchId, fromSeq, toSeq, limit);
    }

    /** Older balls with no commentary, newest first, so recent ones are filled first. */
    public List<Ball> olderWithoutCommentary(String matchId, int belowOrAtSeq, int limit) {
        return db.query("""
                SELECT * FROM balls WHERE match_id = ? AND commentary IS NULL AND seq <= ?
                ORDER BY seq DESC LIMIT ?""", ROW, matchId, belowOrAtSeq, limit);
    }

    /** Only fills an empty line, so two servers can never overwrite each other. */
    public boolean setCommentary(String matchId, int seq, String text) {
        return db.update("UPDATE balls SET commentary = ? WHERE match_id = ? AND seq = ? AND commentary IS NULL",
                text, matchId, seq) == 1;
    }

    public List<Ball> ofCurrentGame(String matchId) {
        return db.query("""
                SELECT * FROM balls WHERE match_id = ? AND game_no =
                    (SELECT game_no FROM balls WHERE match_id = ? ORDER BY seq DESC LIMIT 1)
                ORDER BY seq""", ROW, matchId, matchId);
    }
}
