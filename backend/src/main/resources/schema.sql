CREATE TABLE IF NOT EXISTS users (
  id            SERIAL PRIMARY KEY,
  email         TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,
  name          TEXT NOT NULL,
  role          TEXT NOT NULL DEFAULT 'fan' CHECK (role IN ('fan', 'admin')),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS matches (
  id         TEXT PRIMARY KEY,              -- 'demo'
  team_a     TEXT NOT NULL,
  team_b     TEXT NOT NULL,
  overs      INT  NOT NULL,                 -- overs per innings
  status     TEXT NOT NULL DEFAULT 'live',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- One row per delivery. seq never resets, even when the demo match loops.
-- game_no counts the loops, so over 1 of loop 1 differs from over 1 of loop 2.
CREATE TABLE IF NOT EXISTS balls (
  match_id      TEXT NOT NULL REFERENCES matches(id),
  seq           INT  NOT NULL,
  game_no       INT  NOT NULL,
  innings       INT  NOT NULL CHECK (innings IN (1, 2)),
  over          INT  NOT NULL,              -- 1 = first over
  ball_in_over  INT  NOT NULL,              -- legal balls bowled in the over so far
  batting_team  TEXT NOT NULL,
  batter        TEXT NOT NULL,
  bowler        TEXT NOT NULL,
  runs_bat      INT  NOT NULL DEFAULT 0,    -- runs credited to the batter
  extras        INT  NOT NULL DEFAULT 0,
  extra_type    TEXT CHECK (extra_type IN ('wide', 'noball', 'bye', 'legbye')),
  is_legal      BOOLEAN NOT NULL,           -- false for wides and no-balls
  wicket_type   TEXT,                       -- NULL = no wicket
  player_out    TEXT,
  commentary    TEXT,                       -- filled in later by the AI
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (match_id, seq)
);

-- Finds the balls of one game quickly, even when there are millions of balls.
CREATE INDEX IF NOT EXISTS balls_by_game ON balls (match_id, game_no);

-- The UNIQUE rule is what stops double predictions, even for two requests at once.
CREATE TABLE IF NOT EXISTS predictions (
  id         SERIAL PRIMARY KEY,
  user_id    INT  NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  match_id   TEXT NOT NULL REFERENCES matches(id),
  game_no    INT  NOT NULL,
  innings    INT  NOT NULL,
  over       INT  NOT NULL,
  bucket     TEXT NOT NULL CHECK (bucket IN ('0-5', '6-10', '11+')),
  points     INT,                           -- NULL until the over is scored
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (user_id, match_id, game_no, innings, over)
);

CREATE TABLE IF NOT EXISTS chat_messages (
  id         SERIAL PRIMARY KEY,
  match_id   TEXT NOT NULL REFERENCES matches(id),
  user_id    INT  NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  text       TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS chat_by_match ON chat_messages (match_id, id DESC);

INSERT INTO matches (id, team_a, team_b, overs)
VALUES ('demo', 'Hyderabad Hawks', 'Mumbai Mariners', 5)
ON CONFLICT (id) DO NOTHING;
