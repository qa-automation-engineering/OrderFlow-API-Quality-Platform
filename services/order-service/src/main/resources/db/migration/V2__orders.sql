CREATE TABLE orders (
    id UUID PRIMARY KEY,
    owner VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(64) NOT NULL,
    fingerprint CHAR(64) NOT NULL,
    sku VARCHAR(64) NOT NULL,
    quantity INT NOT NULL CHECK(quantity BETWEEN 1 AND 1000),
    unit_price BIGINT NOT NULL CHECK(unit_price BETWEEN 1 AND 100000000),
    correlation_id UUID NOT NULL,
    status VARCHAR(32) NOT NULL,
    reservation VARCHAR(32) NOT NULL,
    payment VARCHAR(32) NOT NULL,
    delivery VARCHAR(32) NOT NULL,
    cancellation_requested BOOLEAN NOT NULL,
    business_failure BOOLEAN NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE(owner,idempotency_key)
);
CREATE TABLE order_history (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    event_id UUID NOT NULL UNIQUE,
    event_type VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    version BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX orders_owner ON orders(owner,created_at,id);
