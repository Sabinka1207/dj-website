-- Add actor tracking to status history.
-- Actors: 'admin' (Admin Panel), 'system' (auto-reopen), 'claude-code' (future).
-- Nullable to preserve existing rows without backfilling.
ALTER TABLE client_error_status_history
    ADD COLUMN changed_by VARCHAR(255);
