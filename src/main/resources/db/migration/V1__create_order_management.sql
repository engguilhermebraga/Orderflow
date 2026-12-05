CREATE TABLE company (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    timezone VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE company_member (
    company_id UUID NOT NULL REFERENCES company (id) ON DELETE RESTRICT,
    user_id UUID NOT NULL,
    role VARCHAR(16) NOT NULL CHECK (role IN ('CLIENTE', 'ATENDENTE', 'ADMIN')),
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (company_id, user_id)
);

CREATE TABLE operating_configuration (
    id UUID NOT NULL,
    company_id UUID NOT NULL REFERENCES company (id) ON DELETE RESTRICT,
    version INTEGER NOT NULL CHECK (version > 0),
    cancellation_cutoff_minutes INTEGER NOT NULL CHECK (cancellation_cutoff_minutes >= 0),
    status VARCHAR(16) NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'RETIRED')),
    PRIMARY KEY (company_id, id),
    UNIQUE (company_id, version)
);

CREATE UNIQUE INDEX uq_operating_configuration_one_active
    ON operating_configuration (company_id) WHERE status = 'ACTIVE';

CREATE TABLE availability_slot (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    configuration_id UUID NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    capacity INTEGER NOT NULL CHECK (capacity > 0),
    reserved_count INTEGER NOT NULL DEFAULT 0 CHECK (reserved_count >= 0),
    PRIMARY KEY (company_id, id),
    UNIQUE (company_id, starts_at, ends_at),
    FOREIGN KEY (company_id, configuration_id)
        REFERENCES operating_configuration (company_id, id) ON DELETE RESTRICT,
    CHECK (ends_at > starts_at)
);

CREATE TABLE orders (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    customer_user_id UUID NOT NULL,
    availability_slot_id UUID NOT NULL,
    order_number VARCHAR(40) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDENTE'
        CHECK (status IN ('PENDENTE', 'CONFIRMADO', 'EM_PREPARACAO', 'CONCLUIDO', 'CANCELADO')),
    currency CHAR(3) NOT NULL,
    subtotal NUMERIC(19, 4) NOT NULL CHECK (subtotal >= 0),
    total NUMERIC(19, 4) NOT NULL CHECK (total >= 0),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (company_id, id),
    UNIQUE (company_id, order_number),
    FOREIGN KEY (company_id, customer_user_id)
        REFERENCES company_member (company_id, user_id) ON DELETE RESTRICT,
    FOREIGN KEY (company_id, availability_slot_id)
        REFERENCES availability_slot (company_id, id) ON DELETE RESTRICT
);

CREATE INDEX ix_orders_company_status_created_at
    ON orders (company_id, status, created_at DESC, id DESC);
CREATE INDEX ix_orders_company_customer_created_at
    ON orders (company_id, customer_user_id, created_at DESC, id DESC);

CREATE TABLE order_item (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    order_id UUID NOT NULL,
    product_id UUID NOT NULL,
    line_number INTEGER NOT NULL CHECK (line_number > 0),
    product_sku_snapshot VARCHAR(80) NOT NULL,
    product_name_snapshot VARCHAR(160) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(19, 4) NOT NULL CHECK (unit_price >= 0),
    line_total NUMERIC(19, 4) NOT NULL CHECK (line_total >= 0),
    FOREIGN KEY (company_id, order_id)
        REFERENCES orders (company_id, id) ON DELETE RESTRICT,
    UNIQUE (company_id, order_id, line_number)
);

CREATE TABLE order_history (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    order_id UUID NOT NULL,
    actor_user_id UUID,
    actor_role VARCHAR(16) NOT NULL CHECK (actor_role IN ('CLIENTE', 'ATENDENTE', 'ADMIN', 'SYSTEM')),
    action VARCHAR(32) NOT NULL,
    from_status VARCHAR(20),
    to_status VARCHAR(20),
    reason VARCHAR(500),
    occurred_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (company_id, order_id)
        REFERENCES orders (company_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (company_id, actor_user_id)
        REFERENCES company_member (company_id, user_id) ON DELETE RESTRICT,
    CHECK (action <> 'STATUS_CHANGED' OR (from_status IS NOT NULL AND to_status IS NOT NULL))
);

CREATE INDEX ix_order_history_order_time
    ON order_history (company_id, order_id, occurred_at, id);

CREATE TABLE custody_action (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    order_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    actor_role VARCHAR(16) NOT NULL CHECK (actor_role IN ('CLIENTE', 'ATENDENTE', 'ADMIN')),
    action VARCHAR(24) NOT NULL CHECK (action IN ('RELEASE_REQUESTED', 'REFUND_REQUESTED')),
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING')),
    idempotency_key VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (company_id, order_id)
        REFERENCES orders (company_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (company_id, actor_user_id)
        REFERENCES company_member (company_id, user_id) ON DELETE RESTRICT,
    UNIQUE (company_id, order_id, action),
    UNIQUE (company_id, idempotency_key)
);
