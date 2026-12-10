package io.orderflow.runtime;

/** Bounded deterministic pagination shared by operational query endpoints. */
public record QueryPage(int limit,int offset) {
    public QueryPage {
        if(limit<1||limit>100||offset<0)throw new IllegalArgumentException("Invalid pagination");
    }
}
