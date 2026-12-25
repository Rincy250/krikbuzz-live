package com.krikbuzz.match;

import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.Scorecard.MatchDetail;
import com.krikbuzz.match.Scorecard.MatchView;
import com.krikbuzz.match.Scorecard.Score;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class LiveMatchService {
    private final MatchRepository matches;
    private final BallRepository balls;
    private final BallSimulator simulator = new BallSimulator(new Random());
    private final Map<String, MatchState> states = new ConcurrentHashMap<>();
    // Matches never change, so after the first lookup we keep them in memory.
    private final Map<String, CricketMatch> known = new ConcurrentHashMap<>();
    private final List<BallListener> listeners = new CopyOnWriteArrayList<>();

    /** Told about every ball right after it is saved. The WebSocket hub listens here. */
    public interface BallListener {
        /** overFinished is true when this ball was the last one of its over. */
        void bowled(String matchId, Ball ball, Score score, boolean overFinished);
    }

    public void onBall(BallListener listener) {
        listeners.add(listener);
    }

    public LiveMatchService(MatchRepository matches, BallRepository balls) {
        this.matches = matches;
        this.balls = balls;
    }

    /**
     * Bowls one ball: decide it, save it, and only then change the score. "synchronized" means
     * the timer and an admin can never bowl at the same moment and get the same seq.
     */
    public synchronized Optional<Ball> bowl(String matchId) {
        MatchState state = state(matchId);
        Ball ball = simulator.bowl(state);
        if (!balls.save(matchId, ball)) {
            // Another server bowled this seq first. Forget our copy and reload it next time.
            states.remove(matchId);
            return Optional.empty();
        }
        state.add(ball);
        Score score = state.score();
        MatchState.NextBall next = state.nextBall();
        boolean overFinished = next.gameNo() != ball.gameNo() || next.innings() != ball.innings()
                || next.over() != ball.over();
        listeners.forEach(listener -> listener.bowled(matchId, ball, score, overFinished));
        return Optional.of(ball);
    }

    public List<Ball> bowlMany(String matchId, int count) {
        List<Ball> bowled = new ArrayList<>();
        for (int i = 0; i < count; i++) bowl(matchId).ifPresent(bowled::add);
        return bowled;
    }

    public BallRepository balls() {
        return balls;
    }

    public List<Ball> ballsAfter(String matchId, int seq, int limit) {
        find(matchId);
        return balls.after(matchId, seq, limit);
    }

    /** The seq of the newest ball, or 0 if none has been bowled. */
    public int lastSeq(String matchId) {
        return state(matchId).score().lastSeq();
    }

    /** The first over fans can still predict. */
    public Scorecard.Over openOver(String matchId) {
        return state(matchId).openOver();
    }

    public int oversPerInnings(String matchId) {
        return state(matchId).overs();
    }

    /**
     * Runs the action while no ball can be bowled. bowl() uses the same lock, so a
     * prediction can never slip in just as its over starts.
     */
    public synchronized <T> T withBowlingPaused(java.util.function.Supplier<T> action) {
        return action.get();
    }

    public List<MatchView> all() {
        return matches.findAll().stream().map(this::view).toList();
    }

    public MatchDetail detail(String matchId) {
        return new MatchDetail(view(find(matchId)), state(matchId).cards());
    }

    private MatchView view(CricketMatch m) {
        MatchState state = state(m.getId());
        return new MatchView(m.getId(), m.getTeamA(), m.getTeamB(), m.getOvers(), m.getStatus(),
                state.score(), state.openOver());
    }

    /** From memory if we have it, otherwise rebuilt from the balls in the database. */
    private MatchState state(String matchId) {
        return states.computeIfAbsent(matchId, id -> {
            CricketMatch m = find(id);
            return new MatchState(m.getTeamA(), m.getTeamB(), m.getOvers(), balls.ofCurrentGame(id));
        });
    }

    public CricketMatch find(String matchId) {
        CricketMatch cached = known.get(matchId);
        if (cached != null) return cached;
        CricketMatch match = matches.findById(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Match not found"));
        known.put(matchId, match);
        return match;
    }
}
