CREATE TABLE notifications(event_id UUID PRIMARY KEY,order_id UUID NOT NULL,correlation_id UUID NOT NULL,event_type VARCHAR(64) NOT NULL,created_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE INDEX notification_order ON notifications(order_id,created_at,event_id);
