-- Existing invitations start as pending.
BEGIN;
SET LOCAL lock_timeout = '5s';

ALTER TABLE connection_requests
    ADD COLUMN IF NOT EXISTS status varchar(16) NOT NULL DEFAULT 'PENDING'
    CONSTRAINT connection_requests_status_check CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED'));
ALTER TABLE connection_requests ALTER COLUMN status SET DEFAULT 'PENDING';

COMMIT;
