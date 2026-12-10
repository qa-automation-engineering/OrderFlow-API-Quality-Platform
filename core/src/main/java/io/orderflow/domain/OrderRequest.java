package io.orderflow.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;

public record OrderRequest(String owner, String sku, int quantity, long unitPrice) {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");
    public OrderRequest {
        if (owner == null || !IDENTIFIER.matcher(owner).matches()) throw new IllegalArgumentException("Invalid owner");
        if (sku == null || !IDENTIFIER.matcher(sku).matches()) throw new IllegalArgumentException("Invalid sku");
        if (quantity < 1 || quantity > 1000) throw new IllegalArgumentException("Invalid quantity");
        if (unitPrice < 1 || unitPrice > 100_000_000L) throw new IllegalArgumentException("Invalid unit price");
    }
    public long total() { return Math.multiplyExact(quantity, unitPrice); }
    public String fingerprint() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                (owner + "\n" + sku + "\n" + quantity + "\n" + unitPrice).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 unavailable", e); }
    }
    public static String validateIdempotencyKey(String key) {
        Objects.requireNonNull(key, "Idempotency-Key required");
        if (!IDENTIFIER.matcher(key).matches()) throw new IllegalArgumentException("Invalid idempotency key");
        return key;
    }
}
