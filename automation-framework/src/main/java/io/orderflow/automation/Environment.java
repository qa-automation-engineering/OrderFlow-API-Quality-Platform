package io.orderflow.automation;

import java.net.URI;
import java.util.Map;
import java.util.Set;
import java.util.Objects;

/** Deliberately limited to the owned, loopback-only OrderFlow lab. */
public record Environment(URI base,String alice,String bob,String ops,String readerPassword) {
    public Environment {
        Objects.requireNonNull(base,"base");
        if(base.getHost()==null || !Set.of("localhost","127.0.0.1").contains(base.getHost())
                || !"http".equals(base.getScheme()) || base.getPort()!=8080
                || base.getUserInfo()!=null || !base.getPath().isEmpty()
                || base.getQuery()!=null || base.getFragment()!=null)
            throw new IllegalArgumentException("Only the local OrderFlow lab is supported");
        if(alice==null||alice.isBlank()||bob==null||bob.isBlank()||ops==null||ops.isBlank()
                ||readerPassword==null||readerPassword.isBlank())
            throw new IllegalArgumentException("Missing lab credential");
    }

    public static Environment load(){return load(System.getenv());}

    static Environment load(Map<String,String> values){
        return new Environment(URI.create(values.getOrDefault("ORDERFLOW_BASE_URL","http://127.0.0.1:8080")),
            required(values,"ALICE_PASSWORD"),required(values,"BOB_PASSWORD"),
            required(values,"OPS_PASSWORD"),required(values,"DB_READER_PASSWORD"));
    }

    private static String required(Map<String,String> values,String key){
        String value=values.get(key);
        if(value==null||value.isBlank())throw new IllegalStateException("Required test environment variable: "+key);
        return value;
    }

    @Override public String toString(){return "Environment[base="+base+", credentials=REDACTED]";}
}
