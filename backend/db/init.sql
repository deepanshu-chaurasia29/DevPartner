-- Use psql with a new, empty database. An existing profiles table stops installation.
\set ON_ERROR_STOP on
CREATE TABLE profiles (
    account_id varchar(300) PRIMARY KEY,
    provider varchar(16) NOT NULL,
    display_name varchar(255) NOT NULL,
    username varchar(255),
    avatar_url varchar(255),
    created_at timestamptz NOT NULL,
    skills varchar(40)[] NOT NULL DEFAULT '{}'
);
\ir migrations/V3__connection_requests.sql
\ir migrations/V4__connection_request_decisions.sql
\ir migrations/V5__chat_messages.sql
\ir migrations/V6__editable_profiles.sql
\ir migrations/V7__student_profiles.sql
\ir migrations/V8__discovery.sql
\ir migrations/V9__normalize_profiles.sql
\ir migrations/V10__network.sql
