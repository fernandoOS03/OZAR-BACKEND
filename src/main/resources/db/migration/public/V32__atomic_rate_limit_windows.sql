-- One row per rate-limit key lets PostgreSQL serialize concurrent attempts
-- through the unique key instead of racing a count followed by an insert.
CREATE TABLE IF NOT EXISTS public.auth_login_rate_limits (
    rate_limit_key    TEXT PRIMARY KEY,
    window_started_at TIMESTAMPTZ NOT NULL,
    attempts          INTEGER NOT NULL CHECK (attempts > 0)
);

CREATE INDEX IF NOT EXISTS idx_auth_login_rate_limits_window
    ON public.auth_login_rate_limits (window_started_at);
