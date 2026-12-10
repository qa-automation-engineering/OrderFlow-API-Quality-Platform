CREATE TABLE stock(sku VARCHAR(64) PRIMARY KEY,name VARCHAR(128) NOT NULL, available BIGINT NOT NULL CHECK(available>=0),reserved BIGINT NOT NULL CHECK(reserved>=0),sold BIGINT NOT NULL CHECK(sold>=0));
CREATE TABLE reservations(order_id UUID PRIMARY KEY,sku VARCHAR(64) NOT NULL,quantity INT NOT NULL CHECK(quantity>0),status VARCHAR(32) NOT NULL CHECK(status IN ('HELD','RELEASED','COMMITTED','REJECTED')));
INSERT INTO stock VALUES ('SKU-1','Standard item',1000,0,0),('SKU-LOW','Limited item',10,0,0),('SKU-EMPTY','Unavailable item',0,0,0);
