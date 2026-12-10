package io.orderflow.domain;

/** Atomic inventory operations; adapters must lock the corresponding SKU row. */
public final class Inventory {
    private Inventory() {}
    public record Stock(long available, long reserved, long sold) {
        public Stock { if (available < 0 || reserved < 0 || sold < 0) throw new IllegalArgumentException("Negative stock"); }
        public long total() { return Math.addExact(Math.addExact(available, reserved), sold); }
    }
    public static Stock reserve(Stock s, long quantity) {
        positive(quantity);
        if (quantity > s.available) throw new IllegalStateException("Insufficient inventory");
        return new Stock(s.available - quantity, Math.addExact(s.reserved, quantity), s.sold);
    }
    public static Stock release(Stock s, long quantity) {
        positive(quantity);
        if (quantity > s.reserved) throw new IllegalStateException("No matching reservation");
        return new Stock(Math.addExact(s.available, quantity), s.reserved - quantity, s.sold);
    }
    public static Stock commit(Stock s, long quantity) {
        positive(quantity);
        if (quantity > s.reserved) throw new IllegalStateException("No matching reservation");
        return new Stock(s.available, s.reserved - quantity, Math.addExact(s.sold, quantity));
    }
    private static void positive(long q) { if (q <= 0) throw new IllegalArgumentException("Quantity must be positive"); }
}
