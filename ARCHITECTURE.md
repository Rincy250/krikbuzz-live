# Krikbuzz Live: Architecture

## Overview
```mermaid
flowchart LR
  Fan[React app on phone] -- REST /api --> API[Spring Boot]
  Fan <-- WebSocket /ws --> Hub[MatchHub]
  Sim[Ball simulator<br/>1 ball / 2 s] --> Live[LiveMatchService]
  Live -- 1. save ball --> DB[(PostgreSQL<br/>Supabase)]
  Live -- 2. then send --> Hub
  Live --> Pred[Predictions<br/>lock + score]
  Worker[Commentary worker<br/>own timer] -- batch call --> LLM[LLM<br/>Gemini]
  Worker -- line --> Hub
  API --> Ask[Ask + chat moderation] --> LLM
  API --> DB
```
- One Spring Boot app serves the React build, the REST API and the WebSocket, so everything is on one address.
- **Every ball is saved before it is sent.** The database is the full record, and the in-memory score is rebuilt from it after a restart.
- `seq` only ever goes up, even when the match loops, so "send me everything after seq X" always works.
- The AI is never on the ball's path: balls go out at once, and their commentary follows later.


## Data model (PostgreSQL)
| Table | Key columns | Notes |
|---|---|---|
| `users` | id, email (unique), password_hash (BCrypt), name, role (`fan`/`admin`) | Role is read from the DB on every request, not trusted from the token |
| `matches` | id (`demo`), team_a, team_b, overs | Seeded on startup |
| `balls` | **(match_id, seq)** primary key, game_no, innings, over, ball_in_over, batter, bowler, runs_bat, extras, extra_type, is_legal, wicket_type, player_out, commentary | One row per delivery. `seq` never resets; `game_no` counts loops. Index on (match_id, game_no) |
| `predictions` | user_id, match_id, game_no, innings, over, bucket, points | **UNIQUE (user, match, game, innings, over)** stops double predictions even for simultaneous requests |
| `chat_messages` | match_id, user_id, text, created_at | Index on (match_id, id DESC) for the newest 50 |

## Key flows
**A ball is bowled:** simulator → `LiveMatchService.bowl` (synchronized) → save to `balls` → update the in-memory score → `MatchHub` broadcasts on one ordered thread to every fan → predictions for a finished over are scored in one SQL update → leaderboard message.

**A fan reconnects with `since=seq`:** join the room first (live balls queue up) → send stored balls after `seq` from the DB, oldest first → flush the queue, skipping duplicates → live.

**Ask:** common questions answered directly from the scorecard (no AI) → otherwise the AI gets only this match's data and must reply `NOT_IN_DATA` → any number not in the data rejects the answer → fallback refusal.

## Trade-offs
- **One instance, in-memory hub.** Simple and fast (worst spread 42 ms for 50 fans), but it doesn't scale horizontally. Next step: Redis pub/sub between instances (G1).
- **Save first, then send.** Adds a DB round trip (India → Ireland DB) to each ball, but replay is always complete and a restart loses nothing.
- **Raw WebSocket, not STOMP/Socket.IO.** Fewer moving parts and an exact message contract; reconnect and replay are written by hand.
- **JdbcTemplate for hot tables, JPA for users/matches.** Hot paths (balls, predictions, chat) use plain SQL for speed and for `ON CONFLICT` / UNIQUE-based guarantees.
- **AI off the critical path.** Commentary is written later on its own timer, so a slow or failed AI never delays a ball. Cost: lines appear a few seconds after the ball.
- **Free hosting.** Render free tier sleeps after 15 min idle (an external pinger keeps it awake); Gemini's free tier limits AI calls, handled by batching, a 10-minute pause on 429, and fallbacks.
