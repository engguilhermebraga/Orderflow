CREATE TABLE product (
    id UUID NOT NULL,
    company_id UUID NOT NULL REFERENCES company (id) ON DELETE RESTRICT,
    sku VARCHAR(80) NOT NULL,
    name VARCHAR(160) NOT NULL,
    unit_price NUMERIC(19, 4) NOT NULL CHECK (unit_price >= 0),
    currency CHAR(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (company_id, id),
    UNIQUE (company_id, sku)
);

ALTER TABLE order_item
    ADD CONSTRAINT fk_order_item_product
        FOREIGN KEY (company_id, product_id)
            REFERENCES product (company_id, id) ON DELETE RESTRICT;
