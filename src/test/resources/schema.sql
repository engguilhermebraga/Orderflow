CREATE TABLE IF NOT EXISTS company (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    timezone VARCHAR(64) NOT NULL
);

CREATE TABLE IF NOT EXISTS company_member (
    company_id UUID NOT NULL REFERENCES company (id),
    user_id UUID NOT NULL,
    role VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    PRIMARY KEY (company_id, user_id)
);

CREATE TABLE IF NOT EXISTS operating_configuration (
    id UUID NOT NULL,
    company_id UUID NOT NULL REFERENCES company (id),
    version INTEGER NOT NULL,
    cancellation_cutoff_minutes INTEGER NOT NULL,
    timezone VARCHAR(64) NOT NULL,
    slot_duration_minutes INTEGER,
    minimum_lead_time_minutes INTEGER,
    slot_capacity INTEGER,
    created_by UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(16) NOT NULL,
    PRIMARY KEY (company_id, id),
    UNIQUE (company_id, version),
    FOREIGN KEY (company_id, created_by)
        REFERENCES company_member (company_id, user_id)
);

CREATE TABLE IF NOT EXISTS operating_hours (
    company_id UUID NOT NULL,
    configuration_id UUID NOT NULL,
    weekday SMALLINT NOT NULL,
    opens_at TIME NOT NULL,
    closes_at TIME NOT NULL,
    PRIMARY KEY (company_id, configuration_id, weekday, opens_at),
    FOREIGN KEY (company_id, configuration_id)
        REFERENCES operating_configuration (company_id, id)
);

CREATE TABLE IF NOT EXISTS availability_block (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    type VARCHAR(16) NOT NULL,
    starts_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at TIMESTAMP WITH TIME ZONE NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (company_id, id),
    FOREIGN KEY (company_id, created_by)
        REFERENCES company_member (company_id, user_id)
);

CREATE TABLE IF NOT EXISTS availability_slot (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    configuration_id UUID NOT NULL,
    starts_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at TIMESTAMP WITH TIME ZONE NOT NULL,
    capacity INTEGER NOT NULL,
    reserved_count INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (company_id, id),
    UNIQUE (company_id, starts_at, ends_at),
    FOREIGN KEY (company_id, configuration_id)
        REFERENCES operating_configuration (company_id, id)
);

CREATE TABLE IF NOT EXISTS orders (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    customer_user_id UUID NOT NULL,
    availability_slot_id UUID NOT NULL,
    order_number VARCHAR(40) NOT NULL,
    status VARCHAR(20) NOT NULL,
    currency CHAR(3) NOT NULL,
    subtotal NUMERIC(19, 4) NOT NULL,
    total NUMERIC(19, 4) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (company_id, id),
    FOREIGN KEY (company_id, customer_user_id)
        REFERENCES company_member (company_id, user_id),
    FOREIGN KEY (company_id, availability_slot_id)
        REFERENCES availability_slot (company_id, id)
);

CREATE TABLE IF NOT EXISTS product (
    id UUID NOT NULL,
    company_id UUID NOT NULL REFERENCES company (id),
    sku VARCHAR(80) NOT NULL,
    name VARCHAR(160) NOT NULL,
    unit_price NUMERIC(19, 4) NOT NULL,
    currency CHAR(3) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (company_id, id),
    UNIQUE (company_id, sku)
);

CREATE TABLE IF NOT EXISTS order_item (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    order_id UUID NOT NULL,
    product_id UUID NOT NULL,
    line_number INTEGER NOT NULL,
    product_sku_snapshot VARCHAR(80) NOT NULL,
    product_name_snapshot VARCHAR(160) NOT NULL,
    quantity INTEGER NOT NULL,
    unit_price NUMERIC(19, 4) NOT NULL,
    line_total NUMERIC(19, 4) NOT NULL,
    FOREIGN KEY (company_id, order_id) REFERENCES orders (company_id, id),
    FOREIGN KEY (company_id, product_id) REFERENCES product (company_id, id)
);

CREATE TABLE IF NOT EXISTS order_history (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    order_id UUID NOT NULL,
    actor_user_id UUID,
    actor_role VARCHAR(16) NOT NULL,
    action VARCHAR(32) NOT NULL,
    from_status VARCHAR(20),
    to_status VARCHAR(20),
    reason VARCHAR(500),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    FOREIGN KEY (company_id, order_id) REFERENCES orders (company_id, id)
);

CREATE TABLE IF NOT EXISTS custody_action (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    order_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    actor_role VARCHAR(16) NOT NULL,
    action VARCHAR(24) NOT NULL,
    status VARCHAR(16) NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (company_id, order_id) REFERENCES orders (company_id, id),
    UNIQUE (company_id, order_id, action),
    UNIQUE (company_id, idempotency_key)
);
