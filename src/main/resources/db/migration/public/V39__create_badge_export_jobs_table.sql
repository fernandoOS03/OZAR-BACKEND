CREATE TABLE IF NOT EXISTS badge_export_jobs (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    tenant_id VARCHAR(100) NOT NULL,
    status VARCHAR(30) NOT NULL,
    total_participants INT NOT NULL DEFAULT 0,
    download_url TEXT,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_badge_export_jobs_event_tenant ON badge_export_jobs (event_id, tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_badge_export_jobs_created_at ON badge_export_jobs (created_at);
