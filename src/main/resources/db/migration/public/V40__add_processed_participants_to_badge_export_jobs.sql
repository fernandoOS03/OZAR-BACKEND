ALTER TABLE badge_export_jobs ADD COLUMN IF NOT EXISTS processed_participants INT NOT NULL DEFAULT 0;
