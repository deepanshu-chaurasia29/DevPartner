-- Preserve every existing invitation, profile and message.
BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE connection_requests ADD COLUMN IF NOT EXISTS introduction varchar(160);
ALTER TABLE connection_requests DROP CONSTRAINT IF EXISTS connection_requests_status_check;
ALTER TABLE connection_requests ADD CONSTRAINT connection_requests_status_check
    CHECK (status IN ('PENDING','ACCEPTED','REJECTED','WITHDRAWN','DISCONNECTED'));
CREATE INDEX IF NOT EXISTS requests_by_sender ON connection_requests(sender_id,status,id DESC);
CREATE INDEX IF NOT EXISTS requests_by_recipient ON connection_requests(recipient_id,status,id DESC);
-- Treat pre-upgrade messages as already read. Only new sends create unread entries.
ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS unread boolean NOT NULL DEFAULT false;
CREATE INDEX IF NOT EXISTS chat_unread_by_owner ON chat_messages(recipient_id, sender_id, id) WHERE unread;
-- Ordered distinct skill pairs support broad Dice comparisons, including older alias duplicates.
CREATE INDEX IF NOT EXISTS profile_owner_skills ON profile_skills(account_id, skill_key) WHERE skill_key IS NOT NULL;
COMMIT;
