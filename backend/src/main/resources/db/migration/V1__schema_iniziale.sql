-- Schema applicativo "amm" (creato da Flyway). pgvector vive in public.
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;

CREATE SEQUENCE shipment_seq START 1;

-- ---------- tenant e utenti ----------
CREATE TABLE tenant (
    id          uuid PRIMARY KEY,
    code        varchar(50)  NOT NULL UNIQUE,
    name        varchar(200) NOT NULL,
    active      boolean      NOT NULL DEFAULT true,
    created_at  timestamptz  NOT NULL
);

CREATE TABLE app_user (
    id              uuid PRIMARY KEY,
    email           varchar(254) NOT NULL,
    full_name       varchar(200) NOT NULL,
    password_hash   varchar(100) NOT NULL,
    enabled         boolean      NOT NULL DEFAULT true,
    super_admin     boolean      NOT NULL DEFAULT false,
    last_tenant_id  uuid,
    created_at      timestamptz  NOT NULL
);
CREATE UNIQUE INDEX ux_app_user_email ON app_user (lower(email));
ALTER TABLE app_user ADD CONSTRAINT uk_app_user_email UNIQUE (email);

CREATE TABLE membership (
    id          uuid PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    tenant_id   uuid        NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    role        varchar(20) NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER', 'VIEWER')),
    created_at  timestamptz NOT NULL,
    UNIQUE (user_id, tenant_id)
);
CREATE INDEX ix_membership_tenant ON membership (tenant_id);

-- ---------- calendario ----------
CREATE TABLE calendar_event (
    id                uuid PRIMARY KEY,
    tenant_id         uuid         NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    title             varchar(300) NOT NULL,
    description       text,
    location          varchar(300),
    start_at          timestamptz  NOT NULL,
    end_at            timestamptz  NOT NULL,
    all_day           boolean      NOT NULL DEFAULT false,
    visibility        varchar(20)  NOT NULL,
    color             varchar(20),
    organizer_id      uuid,
    organizer_name    varchar(200) NOT NULL,
    organizer_email   varchar(254) NOT NULL,
    reminder_minutes  integer,
    reminder_sent_at  timestamptz,
    cancelled         boolean      NOT NULL DEFAULT false,
    sequence          integer      NOT NULL DEFAULT 0,
    created_at        timestamptz  NOT NULL,
    updated_at        timestamptz  NOT NULL,
    CHECK (end_at > start_at)
);
CREATE INDEX ix_event_tenant_range ON calendar_event (tenant_id, start_at, end_at);
CREATE INDEX ix_event_reminders ON calendar_event (start_at) WHERE reminder_minutes IS NOT NULL AND reminder_sent_at IS NULL AND cancelled = false;

CREATE TABLE event_attendee (
    id            uuid PRIMARY KEY,
    tenant_id     uuid         NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    event_id      uuid         NOT NULL REFERENCES calendar_event (id) ON DELETE CASCADE,
    email         varchar(254) NOT NULL,
    name          varchar(200),
    user_id       uuid,
    status        varchar(20)  NOT NULL,
    rsvp_token    varchar(64)  NOT NULL UNIQUE,
    responded_at  timestamptz,
    UNIQUE (event_id, email)
);

-- ---------- canali ----------
CREATE TABLE channel (
    id             uuid PRIMARY KEY,
    tenant_id      uuid         NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    name           varchar(150) NOT NULL,
    kind           varchar(30)  NOT NULL CHECK (kind IN ('PUSH_API', 'PULL_API', 'EMAIL_PROVIDER')),
    description    text,
    active         boolean      NOT NULL DEFAULT true,
    config         jsonb        NOT NULL DEFAULT '{}',
    secret_enc     text,
    field_mapping  jsonb        NOT NULL DEFAULT '{}',
    poll_minutes   integer,
    last_sync_at   timestamptz,
    last_status    varchar(20),
    last_message   text,
    created_at     timestamptz  NOT NULL
);
CREATE INDEX ix_channel_tenant ON channel (tenant_id, kind);

CREATE TABLE channel_sync_log (
    id           uuid PRIMARY KEY,
    tenant_id    uuid        NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    channel_id   uuid        NOT NULL REFERENCES channel (id) ON DELETE CASCADE,
    started_at   timestamptz NOT NULL,
    finished_at  timestamptz NOT NULL,
    ok           boolean     NOT NULL,
    created      integer     NOT NULL,
    updated      integer     NOT NULL,
    failed       integer     NOT NULL,
    message      text
);
CREATE INDEX ix_sync_log_channel ON channel_sync_log (channel_id, started_at DESC);

-- ---------- spedizioni (griglia) ----------
CREATE TABLE shipment (
    id                 uuid PRIMARY KEY,
    tenant_id          uuid         NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    reference          varchar(30)  NOT NULL,
    channel_id         uuid REFERENCES channel (id) ON DELETE SET NULL,
    external_id        varchar(200),
    status             varchar(30)  NOT NULL,
    carrier            varchar(100),
    tracking_number    varchar(100),
    tracking_url       varchar(500),
    recipient_name     varchar(200),
    recipient_company  varchar(200),
    address            varchar(300),
    city               varchar(120),
    zip                varchar(20),
    province           varchar(10),
    country            varchar(2),
    email              varchar(254),
    phone              varchar(50),
    packages           integer,
    weight_kg          numeric(10, 3),
    cod_amount         numeric(12, 2),
    ship_date          date,
    delivered_at       timestamptz,
    notes              text,
    notify_recipient   boolean      NOT NULL DEFAULT false,
    custom             jsonb        NOT NULL DEFAULT '{}',
    created_by         varchar(200),
    updated_by         varchar(200),
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 0,
    UNIQUE (tenant_id, reference)
);
CREATE UNIQUE INDEX ux_shipment_channel_ext ON shipment (tenant_id, channel_id, external_id) WHERE external_id IS NOT NULL;
CREATE INDEX ix_shipment_tenant_updated ON shipment (tenant_id, updated_at DESC);
CREATE INDEX ix_shipment_tenant_status ON shipment (tenant_id, status);
CREATE INDEX ix_shipment_custom ON shipment USING gin (custom);

CREATE TABLE shipment_event (
    id           uuid PRIMARY KEY,
    tenant_id    uuid        NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    shipment_id  uuid        NOT NULL REFERENCES shipment (id) ON DELETE CASCADE,
    status       varchar(30) NOT NULL,
    location     varchar(200),
    note         text,
    author       varchar(200),
    occurred_at  timestamptz NOT NULL
);
CREATE INDEX ix_shipment_event ON shipment_event (shipment_id, occurred_at DESC);

CREATE TABLE shipment_column (
    id          uuid PRIMARY KEY,
    tenant_id   uuid         NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    col_key     varchar(60)  NOT NULL,
    label       varchar(100) NOT NULL,
    type        varchar(20)  NOT NULL,
    options     jsonb        NOT NULL DEFAULT '[]',
    created_at  timestamptz  NOT NULL,
    UNIQUE (tenant_id, col_key)
);

CREATE TABLE grid_layout (
    id         uuid PRIMARY KEY,
    tenant_id  uuid        NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    grid       varchar(50) NOT NULL,
    columns    jsonb       NOT NULL DEFAULT '[]',
    UNIQUE (tenant_id, grid)
);

-- ---------- pannello API ----------
CREATE TABLE api_key (
    id            uuid PRIMARY KEY,
    tenant_id     uuid         NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    name          varchar(150) NOT NULL,
    prefix        varchar(16)  NOT NULL UNIQUE,
    key_hash      varchar(64)  NOT NULL,
    scopes        jsonb        NOT NULL DEFAULT '[]',
    channel_id    uuid REFERENCES channel (id) ON DELETE CASCADE,
    active        boolean      NOT NULL DEFAULT true,
    expires_at    timestamptz,
    last_used_at  timestamptz,
    created_by    varchar(200),
    created_at    timestamptz  NOT NULL
);

CREATE TABLE api_usage_log (
    id           uuid PRIMARY KEY,
    tenant_id    uuid         NOT NULL,
    api_key_id   uuid,
    method       varchar(10)  NOT NULL,
    path         varchar(500) NOT NULL,
    status       integer      NOT NULL,
    duration_ms  bigint       NOT NULL,
    at           timestamptz  NOT NULL
);
CREATE INDEX ix_api_usage_tenant_at ON api_usage_log (tenant_id, at DESC);

-- ---------- posta personale ----------
CREATE TABLE user_mailbox (
    id                   uuid PRIMARY KEY,
    tenant_id            uuid         NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    user_id              uuid         NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    provider_channel_id  uuid REFERENCES channel (id) ON DELETE SET NULL,
    email_address        varchar(254) NOT NULL,
    display_name         varchar(200),
    username             varchar(254) NOT NULL,
    password_enc         text         NOT NULL,
    imap_host            varchar(200),
    imap_port            integer,
    imap_security        varchar(10),
    smtp_host            varchar(200),
    smtp_port            integer,
    smtp_security        varchar(10),
    signature            text,
    verified_at          timestamptz,
    last_error           text,
    created_at           timestamptz  NOT NULL,
    UNIQUE (tenant_id, user_id)
);

-- ---------- conoscenza ----------
CREATE TABLE knowledge_note (
    id          uuid PRIMARY KEY,
    tenant_id   uuid         NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    title       varchar(200) NOT NULL,
    content     text         NOT NULL,
    tags        jsonb        NOT NULL DEFAULT '[]',
    sources     jsonb        NOT NULL DEFAULT '[]',
    created_by  varchar(200),
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL
);
CREATE UNIQUE INDEX ux_note_title ON knowledge_note (tenant_id, lower(title));

-- ---------- Spring AI (pgvector) ----------
CREATE TABLE vector_store (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    content    text,
    metadata   json,
    embedding  public.vector(${embedding_dimensions})
);
CREATE INDEX ix_vector_store_embedding ON vector_store USING hnsw (embedding public.vector_cosine_ops);
CREATE INDEX ix_vector_store_tenant ON vector_store ((metadata ->> 'tenantId'));
