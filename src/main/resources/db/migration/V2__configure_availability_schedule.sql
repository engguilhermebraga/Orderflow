ALTER TABLE operating_configuration
    ADD COLUMN timezone VARCHAR(64);

UPDATE operating_configuration configuration
SET timezone = company.timezone
FROM company
WHERE company.id = configuration.company_id;

ALTER TABLE operating_configuration
    ALTER COLUMN timezone SET NOT NULL,
    ADD COLUMN slot_duration_minutes INTEGER CHECK (slot_duration_minutes > 0),
    ADD COLUMN minimum_lead_time_minutes INTEGER CHECK (minimum_lead_time_minutes >= 0),
    ADD COLUMN slot_capacity INTEGER CHECK (slot_capacity > 0),
    ADD COLUMN created_by UUID,
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE operating_configuration
    ADD CONSTRAINT fk_operating_configuration_created_by
        FOREIGN KEY (company_id, created_by)
            REFERENCES company_member (company_id, user_id) ON DELETE RESTRICT;

CREATE TABLE operating_hours (
    company_id UUID NOT NULL,
    configuration_id UUID NOT NULL,
    weekday SMALLINT NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    opens_at TIME NOT NULL,
    closes_at TIME NOT NULL,
    PRIMARY KEY (company_id, configuration_id, weekday, opens_at),
    FOREIGN KEY (company_id, configuration_id)
        REFERENCES operating_configuration (company_id, id) ON DELETE RESTRICT,
    CHECK (closes_at > opens_at)
);

CREATE TABLE availability_block (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    type VARCHAR(16) NOT NULL CHECK (type IN ('BLOCK', 'HOLIDAY')),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (company_id, id),
    FOREIGN KEY (company_id, created_by)
        REFERENCES company_member (company_id, user_id) ON DELETE RESTRICT,
    CHECK (ends_at > starts_at)
);

CREATE INDEX ix_availability_block_company_range
    ON availability_block (company_id, starts_at, ends_at);
