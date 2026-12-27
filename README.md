# Krikbuzz Live

A real-time cricket match centre with AI commentary, predictions and fan chat.

**Live:** https://krikbuzz-live-49bk.onrender.com (the `demo` match is always live: one ball every ~2 seconds, looping forever)

## Test logins
| Role | Email | Password |
|---|---|---|
| Fan | `fan@krikbuzz.demo` | `KrikbuzzFan#2026` |
| Admin | `admin@krikbuzz.demo` | `KrikbuzzAdmin#2026` |

Anyone can also sign up as a fan. The admin can't be created by sign-up; it comes from `ADMIN_EMAIL` / `ADMIN_PASSWORD` on the server. Logged in as admin, a **Bowl 6 balls** button appears on the scoreboard.

## Feature status
| Item | Status |
|---|---|
| M1 Auth, fan/admin roles checked on the server | Done |
| M2 Sequenced balls, scoreboard (legal balls only for overs), run rate | Done |
| M3 Fan-out within 1 s, reconnect replay in order | Done, load-tested with 50 fans (below) |
| M4 Predictions: lock at over start, one per over, 10/3 points, live leaderboard | Done |
| M5 Chat: 5 per 10 s, AI moderation with 422 | Done (word filter always on; AI layer when quota allows) |
| M6 AI commentary that never blocks the feed, grounded Ask | Done. On Gemini's free tier the quota runs out (429); the app then pauses AI for 10 min and uses data-built answers, never invented numbers |
| M7 Responsive mobile UI, loading/empty/error states, keyboard and screen reader basics | Done |
| G1 Redis pub/sub across 2 instances | Not built; design in ARCHITECTURE.md |
| G2 AI innings summary | Not built |
| Bonus: push, PWA, voice Ask | Not built |

## AI usage log
- **Coding assistant:** I used Claude (Anthropic) as a step-by-step guide: planning the steps, explaining Spring Boot and WebSocket concepts, drafting code, and debugging test failures and deploy errors. I ran, tested and deployed every step myself, and fixed issues found on my machine and on Render (DB pool limits, a sign-up focus bug, the load test).
- **AI inside the app:** Gemini through its OpenAI-style API (`LLM_BASE_URL`, `LLM_MODEL`, `LLM_API_KEY`), used for commentary, Ask and chat moderation. Guardrails: temperature 0, only stored match data is sent, any answer with a number not in the data is rejected, per-minute budget, 10-minute pause after a 429, safe fallbacks for every feature.

See **ARCHITECTURE.md** for the diagram, data model and trade-offs.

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
- Every 15 s, all new balls get a line. The AI writes them in **one batched call**, at most once every 2 minutes (`COMMENTARY_AI_EVERY_MS`), so a free plan's daily quota lasts all day. Balls in between get a plain line from the data.
- If the AI provider says the quota is used up (429), all AI calls pause for 10 minutes and every feature falls back safely.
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

## Load test: 50 fans on the live site
`backend/src/test/java/com/krikbuzz/load/LiveLoadTest.java` (run its `main`, not part of `mvn test`) connects 50 WebSocket fans to the deployed site from India to the Frankfurt server, watches for 60 s, and drops one extra fan for 10 s.

| Check | Result |
|---|---|
| Balls that reached all 50 fans | **28 of 28** |
| Time between the first and last fan getting a ball | median **9 ms**, worst **42 ms** (limit 1,000 ms) |
| Reconnect replay | dropped after ball 124407, got **23 balls back, in order, no gaps** |

## What breaks first at 100,000 fans, and the fix
1. **One server's WebSocket connections and memory.** A single small instance can't hold 100k open sockets. Fix: run several instances behind a load balancer, and share balls between them with **Redis pub/sub** (each instance sends to its own fans). Replay still works because it reads from the database.
2. **Sending time per ball.** One thread writing to 100k sockets gets slow. Fix: spread fans across instances, and drop fans that stop reading (already done: a slow fan is cut off instead of holding up others).
3. **The database on reconnect storms.** If many fans reconnect at once, each replay is a query. Fix: keep recent balls in memory or Redis, so only fans who were away a long time hit the database.
4. **AI limits.** Commentary is already one batched call, shared by all fans. Ask is rate-limited per address and answers common questions with no AI; at scale, cache answers per score.

## Progress
- [x] Step 1: database schema, auth, roles
- [x] Step 2: ball simulator, scorecard, `balls?since=`
- [x] Step 3: WebSocket fan-out, reconnect replay, deploy
- [x] Step 4: predictions, locking, scoring, live leaderboard
- [x] Step 5: fan chat, rate limit, AI moderation
- [x] Step 6: AI commentary, Ask the match
- [x] Step 7: React mobile UI (live score, ball feed, predictions, leaderboard, chat, ask)
- [x] Step 8: 50-fan load test on the live site, final README
