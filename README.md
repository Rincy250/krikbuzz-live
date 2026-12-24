# Krikbuzz Live

A real-time cricket match centre with AI commentary, predictions and fan chat.

## Stack
React (Vite), Java 17 with Spring Boot 3.5, WebSockets, PostgreSQL (Supabase), deployed on Render with Docker.

## Run the backend
1. Copy `backend/.env.example` to `backend/.env` and fill in the values.
2. In `backend`, run `mvn spring-boot:run`. The tables are created on startup.
3. Open http://localhost:8080 to watch the live feed.

## Test
In `backend`, run `mvn test`. Tests use the database in `.env` and delete what they create.

## API
| Method | Path | What it does |
|---|---|---|
| GET | `/api/health` | `{ "status": "ok" }` |
| POST | `/api/auth/signup`, `/api/auth/login` | Returns `{ token, user }` |
| GET | `/api/matches` | All matches with the live score |
| GET | `/api/matches/:id` | Score plus batting and bowling cards |
| GET | `/api/matches/:id/balls?since=<seq>` | Every ball after `seq`, oldest first |
| POST | `/api/matches/:id/simulate` | Admin only. Bowls 1 to 36 balls now |
| POST | `/api/matches/:id/predictions` | Logged in. `{innings, over, bucket}` with bucket `0-5`, `6-10` or `11+` |
| GET | `/api/matches/:id/predictions` | Logged in. Your predictions and points |
| GET | `/api/matches/:id/leaderboard` | Top 50 fans of the match |
| WS | `/ws?matchId=<id>&since=<seq>` | Missed balls after `seq`, then every new ball |

## Predictions
- `GET /api/matches/:id` returns `openOver`: the first over that can still be predicted.
- An over **locks when its first ball is bowled**, wides included. A late prediction gets **423 Locked**.
- One prediction per fan per over. A second one gets **409 Conflict**, even if both arrive at the same moment, because the database has a UNIQUE rule on (fan, match, game, innings, over).
- When the over ends: **10 points** for the right bucket, **3** for the bucket next to it (0-5 and 6-10, or 6-10 and 11+), **0** otherwise. Live fans then get a `{"type":"leaderboard"}` message on the WebSocket.
- If an innings ends early, predictions for overs that were never bowled stay unscored.

## How a reconnecting fan gets missed balls
1. The fan reconnects with the last `seq` it saw.
2. The server adds the fan to the match's room **first**, so new balls queue up instead of being lost.
3. It sends every stored ball after `seq` from the database, oldest first.
4. It sends the queued balls, skipping any it already sent, and then switches the fan to live.

Every ball is saved before it is sent, so the database is always the full record.

## Progress
- [x] Step 1: database schema, auth, roles
- [x] Step 2: ball simulator, scorecard, `balls?since=`
- [x] Step 3: WebSocket fan-out, reconnect replay, deploy
- [x] Step 4: predictions, locking, scoring, live leaderboard
