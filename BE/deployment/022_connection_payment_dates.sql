BEGIN;
ALTER TABLE connection_payments ADD COLUMN IF NOT EXISTS original_consumer_paid_at TIMESTAMPTZ;
ALTER TABLE connection_payments ADD COLUMN IF NOT EXISTS original_provider_paid_at TIMESTAMPTZ;
ALTER TABLE connection_payments ADD COLUMN IF NOT EXISTS original_paid_at TIMESTAMPTZ;
ALTER TABLE job_matches ADD COLUMN IF NOT EXISTS original_connection_succeeded_at TIMESTAMPTZ;
ALTER TABLE job_matches ADD COLUMN IF NOT EXISTS original_chat_unlocked_at TIMESTAMPTZ;
COMMIT;
