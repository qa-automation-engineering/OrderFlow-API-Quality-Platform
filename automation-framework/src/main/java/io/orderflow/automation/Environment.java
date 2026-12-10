package io.orderflow.automation;
import java.net.URI;
import java.util.Set;
/** Deliberately limited to the owned, loopback-only OrderFlow lab. */
public record Environment(URI base,String alice,String bob,String ops,String readerPassword) {
    public Environment {
        if(!Set.of("localhost","127.0.0.1").contains(base.getHost()) || !"http".equals(base.getScheme()) || base.getPort()!=8080 || base.getUserInfo()!=null || !base.getPath().isEmpty())throw new IllegalArgumentException("Only the local OrderFlow lab is supported");
    }
    public static Environment load(){return new Environment(URI.create(System.getenv().getOrDefault("ORDERFLOW_BASE_URL","http://127.0.0.1:8080")),required("ALICE_PASSWORD"),required("BOB_PASSWORD"),required("OPS_PASSWORD"),required("DB_READER_PASSWORD"));}
    private static String required(String key){String v=System.getenv(key);if(v==null||v.isBlank())throw new IllegalStateException("Required test environment variable: "+key);return v;}
}
