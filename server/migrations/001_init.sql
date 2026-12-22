-- Amounts are integers in 1/10000 peso ("units"): exact comparisons, no floating point.
CREATE TABLE utilities (
  id          text PRIMARY KEY CHECK (id ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND length(id) <= 80),
  kind        text NOT NULL CHECK (kind IN ('electric', 'water')),
  code        text UNIQUE,               -- acronym used by the Meter Reader app (electric only)
  name        text NOT NULL,
  region      text NOT NULL,
  area        text NOT NULL
);

CREATE TABLE contributors (
  id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  email        text,                     -- NULL once the account is deleted
  email_key    text UNIQUE,              -- normalised: one mailbox = one account
  display_name text NOT NULL,
  role         text NOT NULL DEFAULT 'contributor' CHECK (role IN ('contributor', 'moderator')),
  points       integer NOT NULL DEFAULT 0, -- always = SUM(points_ledger.delta), written in the same transaction
  created_at   timestamptz NOT NULL DEFAULT now(),
  deleted_at   timestamptz
);
CREATE UNIQUE INDEX contributors_name ON contributors (lower(display_name)) WHERE deleted_at IS NULL;
CREATE INDEX contributors_rank ON contributors (points DESC, id) WHERE deleted_at IS NULL;

CREATE TABLE login_codes (
  email_key  text PRIMARY KEY,
  code_hash  bytea NOT NULL,
  attempts   smallint NOT NULL DEFAULT 0,
  sent_at    timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL
);

CREATE TABLE sessions (
  token_hash     bytea PRIMARY KEY,      -- SHA-256: a database leak does not leak usable tokens
  contributor_id bigint NOT NULL REFERENCES contributors ON DELETE CASCADE,
  created_at     timestamptz NOT NULL DEFAULT now(),
  expires_at     timestamptz NOT NULL
);
CREATE INDEX sessions_contributor ON sessions (contributor_id);

CREATE TABLE contributions (
  id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  utility_id     text NOT NULL REFERENCES utilities,
  contributor_id bigint NOT NULL REFERENCES contributors,
  period         text NOT NULL CHECK (period ~ '^\d{4}-(0[1-9]|1[0-2])$'),
  amounts        integer[] NOT NULL,     -- electric: [per kWh]; water: [minimum, 11-20, 21-30, 31-40, 41+]
  source         text NOT NULL CHECK (source IN ('bill', 'official_post', 'office')),
  source_url     text,
  status         text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'verified', 'rejected', 'superseded')),
  needs_review   boolean NOT NULL DEFAULT false, -- unusual value: votes alone cannot verify it
  confirms       integer NOT NULL DEFAULT 0,
  disputes       integer NOT NULL DEFAULT 0,
  created_at     timestamptz NOT NULL DEFAULT now(),
  settled_at     timestamptz
);
-- Hard guarantees, whatever the application code does:
CREATE UNIQUE INDEX contributions_one_verified ON contributions (utility_id, period) WHERE status = 'verified';
CREATE UNIQUE INDEX contributions_one_each ON contributions (contributor_id, utility_id, period) WHERE status IN ('pending', 'verified');
CREATE INDEX contributions_queue ON contributions (id) WHERE status = 'pending';
CREATE INDEX contributions_mine ON contributions (contributor_id, id DESC);
CREATE INDEX contributions_key ON contributions (utility_id, period);

CREATE TABLE votes (
  contribution_id bigint NOT NULL REFERENCES contributions,
  contributor_id  bigint NOT NULL REFERENCES contributors,
  agrees          boolean NOT NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (contribution_id, contributor_id)
);
CREATE INDEX votes_contributor ON votes (contributor_id);

CREATE TABLE points_ledger (
  id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  contributor_id  bigint NOT NULL REFERENCES contributors,
  contribution_id bigint NOT NULL REFERENCES contributions,
  reason          text NOT NULL,
  delta           integer NOT NULL,
  created_at      timestamptz NOT NULL DEFAULT now(),
  UNIQUE (contributor_id, contribution_id, reason) -- the same event can never pay twice
);
CREATE INDEX points_ledger_time ON points_ledger (created_at, contributor_id);

CREATE TABLE utility_suggestions (
  id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  contributor_id bigint NOT NULL REFERENCES contributors,
  kind           text NOT NULL CHECK (kind IN ('electric', 'water')),
  name           text NOT NULL,
  area           text NOT NULL,
  status         text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'accepted', 'declined')),
  created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX utility_suggestions_open ON utility_suggestions (kind, lower(name)) WHERE status = 'pending';
