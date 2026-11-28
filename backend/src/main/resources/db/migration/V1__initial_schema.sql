CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE app_user (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(320) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'STUDENT',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_app_user_role CHECK (role IN ('STUDENT', 'ADMIN'))
);

CREATE TABLE room (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source_key VARCHAR(180) UNIQUE,
    name VARCHAR(120) NOT NULL UNIQUE,
    building VARCHAR(120),
    floor INTEGER,
    capacity INTEGER,
    projector BOOLEAN NOT NULL DEFAULT false,
    outlets BOOLEAN NOT NULL DEFAULT false,
    board BOOLEAN NOT NULL DEFAULT false,
    notes TEXT,
    active BOOLEAN NOT NULL DEFAULT true,
    source_seen_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_room_capacity CHECK (capacity IS NULL OR capacity > 0)
);

CREATE TABLE class_meeting (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_id UUID NOT NULL REFERENCES room(id),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    week_type VARCHAR(12) NOT NULL DEFAULT 'BOTH',
    title VARCHAR(240),
    source_key VARCHAR(200),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_class_meeting_period CHECK (ends_at > starts_at),
    CONSTRAINT ck_class_meeting_week_type CHECK (week_type IN ('BOTH', 'NUMERATOR', 'DENOMINATOR')),
    CONSTRAINT uq_class_meeting_source UNIQUE (source_key)
);
CREATE INDEX ix_class_meeting_room_time ON class_meeting (room_id, starts_at, ends_at);

CREATE TABLE reservation (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_id UUID NOT NULL REFERENCES room(id),
    user_id UUID NOT NULL REFERENCES app_user(id),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    purpose VARCHAR(500),
    conflict_reason VARCHAR(500),
    reminder_sent_at TIMESTAMPTZ,
    conflict_notified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_reservation_period CHECK (ends_at > starts_at),
    CONSTRAINT ck_reservation_status CHECK (status IN ('ACTIVE', 'CANCELLED', 'CONFLICTED'))
);
CREATE INDEX ix_reservation_user_created ON reservation(user_id, created_at DESC);
CREATE INDEX ix_reservation_room_time ON reservation(room_id, starts_at, ends_at);

-- PostgreSQL itself rejects overlapping active reservations, including concurrent inserts.
ALTER TABLE reservation ADD CONSTRAINT ex_reservation_no_overlap
    EXCLUDE USING gist (room_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&)
    WHERE (status IN ('ACTIVE', 'CONFLICTED'));

CREATE TABLE source_sync_state (
    id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    last_attempt_at TIMESTAMPTZ,
    last_success_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL DEFAULT 'NOT_CONFIGURED',
    message VARCHAR(500)
);
INSERT INTO source_sync_state(id, status, message) VALUES (1, 'NOT_CONFIGURED', 'Parser adapter is not configured yet');
