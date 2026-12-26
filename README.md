# Krikbuzz Live

A real-time cricket match centre with AI commentary, predictions and fan chat.

## Stack
React (Vite), Java 17 with Spring Boot 3.5, WebSockets, PostgreSQL (Supabase), deployed on Render with Docker.

## Project layout
- `backend/`: Spring Boot API, WebSocket hub, simulator, AI features
- `frontend/`: React (Vite) mobile-first app
- `Dockerfile`: builds both. Spring Boot serves the React app, so the app, API and WebSocket share one address.

## Run the frontend (optional, needs Node 22)
In `frontend`, run `npm install` then `npm run dev`, and open http://localhost:5173. It talks to the backend on port 8080.

## Run the backend
1. Copy `backend/.env.example` to `backend/.env` and fill in the values.
2. In `backend`, run `mvn spring-boot:run`. The tables are created on startup.
3. Open http://localhost:8080/api/health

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
| POST | `/api/matches/:id/chat` | Logged in. `{text}`. 400 bad text, 429 too fast, 422 blocked |
| GET | `/api/matches/:id/chat` | The newest 50 messages |
| POST | `/api/matches/:id/ask` | `{question}` → `{answer}`. Open to all, 5 per 30 s per address |
| WS | `/ws?matchId=<id>&since=<seq>` | Missed balls after `seq`, then every new ball |

## Predictions
- `GET /api/matches/:id` returns `openOver`: the first over that can still be predicted.
- An over **locks when its first ball is bowled**, wides included. A late prediction gets **423 Locked**.
- One prediction per fan per over. A second one gets **409 Conflict**, even if both arrive at the same moment, because the database has a UNIQUE rule on (fan, match, game, innings, over).
- When the over ends: **10 points** for the right bucket, **3** for the bucket next to it (0-5 and 6-10, or 6-10 and 11+), **0** otherwise. Live fans then get a `{"type":"leaderboard"}` message on the WebSocket.
- If an innings ends early, predictions for overs that were never bowled stay unscored.

## Fan chat
- 1 to 280 characters, logged-in fans only.
- **Rate limit:** 5 messages per fan in any 10 seconds (a sliding window). The 6th gets **429**. Blocked messages count too.
- **Moderation, two layers:** a quick word check catches obvious abuse (including tricks like `f u c k` or `sh1t`) instantly, even if the AI is down. Everything else is judged by the AI. Abuse gets **422** and is never saved or shown.
- Accepted messages are saved, then pushed to live fans as `{"type":"chat"}`.

## AI setup
Any OpenAI-style API works. Set `LLM_API_KEY` (and `LLM_BASE_URL` / `LLM_MODEL` to switch provider). The default is Gemini. `LLM_MAX_PER_MINUTE` keeps calls inside the free plan's limit; when the AI is off, slow or over budget, every feature falls back safely instead of failing.

## AI commentary
- Written on its own timer, so the live feed **never waits for the AI**. Balls go out first; their line follows as `{"type":"commentary","seq":...}`.
- All new balls go to the AI in **one call** (default every 15 s), to stay inside the free plan.
- The AI sees only each ball's facts: over, bowler, batter, runs, extras, wicket.
- **Guardrail:** a line with any number not in that ball's data is thrown away. That ball, and any ball the AI can't reach (AI off, over its limit, or after a restart), gets a plain line written from the data. So every ball has a line, and no line invents a number.

## Ask the match: how the AI is stopped from inventing stats
1. **Common questions are answered with no AI at all**, straight from the scorecard: top scorer, most wickets, sixes, fours, score, run rate, target, who is batting or bowling, result.
2. Other questions go to the AI with **only this match's stored data**, and it must reply `NOT_IN_DATA` if the data can't answer.
3. **Any AI answer containing a number that is not in that data is rejected.**
4. If the AI is off, slow or refuses, the answer is: *"I can only answer from this match's data, and it doesn't tell me that."*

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
- [x] Step 5: fan chat, rate limit, AI moderation
- [x] Step 6: AI commentary, Ask the match
- [x] Step 7: React mobile UI (live score, ball feed, predictions, leaderboard, chat, ask)
