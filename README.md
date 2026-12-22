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
| WS | `/ws?matchId=<id>&since=<seq>` | Missed balls after `seq`, then every new ball |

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
