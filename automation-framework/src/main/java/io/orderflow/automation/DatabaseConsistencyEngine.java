package io.orderflow.automation;

import java.sql.*;
import java.util.UUID;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashMap;
import io.qameta.allure.Allure;

/** Read-only, service-specific credentials. No cross-service writes or arbitrary query endpoint. */
public final class DatabaseConsistencyEngine {
    @FunctionalInterface interface Connections {Connection open(String service) throws SQLException;}
    private final Connections connections;
    public DatabaseConsistencyEngine(Environment environment){
        this(service->DriverManager.getConnection("jdbc:postgresql://127.0.0.1:15432/"+service+"_db?connectTimeout=3&socketTimeout=5",
                service+"_reader",environment.readerPassword()));
    }
    DatabaseConsistencyEngine(Connections connections){this.connections=connections;}

    private Map<String,Object> row(String service,String sql,UUID id){
        try(Connection c=connections.open(service)){
            c.setReadOnly(true);
            try(PreparedStatement p=c.prepareStatement(sql)){
                p.setObject(1,id);p.setQueryTimeout(5);
                try(ResultSet rs=p.executeQuery()){
                    if(!rs.next())return Map.of();
                    Map<String,Object> values=new LinkedHashMap<>();
                    var md=rs.getMetaData();
                    for(int i=1;i<=md.getColumnCount();i++)values.put(md.getColumnLabel(i),rs.getObject(i));
                    if(rs.next())throw new AssertionError("More than one row for aggregate");
                    Allure.addAttachment("DB "+service,"text/plain",values.toString(),".txt");
                    return Map.copyOf(values);
                }
            }
        }catch(SQLException ex){throw new AssertionError("Read-only database verification failed: "+service,ex);}
    }
    public Map<String,Object> order(UUID id){return row("order","select status,reservation,payment,delivery,version from orders where id=?",id);}
    public Map<String,Object> payment(UUID id){return row("payment","select requested,captured,refunded,status from payments where order_id=?",id);}
    public Map<String,Object> reservation(UUID id){return row("inventory","select sku,quantity,status from reservations where order_id=?",id);}
    public Map<String,Object> delivery(UUID id){return row("delivery","select status from deliveries where order_id=?",id);}
    public Map<String,Object> notifications(UUID id){return row("notification","select count(*) as count,count(distinct event_id) as distinct_count from notifications where order_id=?",id);}
    public Map<String,Object> orderStartInbox(UUID id){return row("order","select count(*) as count from inbox where event_id=?",id);}
    /** Aggregate recovery state; no raw failed payload or arbitrary SQL is exposed. */
    public Map<String,Object> recovery(String service,UUID id){
        if(!Set.of("order","inventory","payment","delivery","notification").contains(service))
            throw new IllegalArgumentException("Unknown recovery service");
        return row(service,"select count(*) as count, count(case when status='RECOVERED' then 1 end) as recovered_count, count(case when status='QUARANTINED' then 1 end) as quarantined_count, coalesce(sum(attempts),0) as attempts from dead_letter_recovery where order_id=?",id);
    }
    public void assertCancelled(UUID id){
        var o=order(id);var p=payment(id);var r=reservation(id);var d=delivery(id);
        if(!"CANCELLED".equals(o.get("status")))throw new AssertionError("Order not cancelled");
        if(!r.isEmpty()&&!Set.of("RELEASED","REJECTED").contains(r.get("status")))throw new AssertionError("Active reservation: "+r);
        if(!p.isEmpty()&&((Number)p.get("captured")).longValue()!=((Number)p.get("refunded")).longValue())throw new AssertionError("Unbalanced payment: "+p);
        if(!d.isEmpty()&&!"CANCELLED".equals(d.get("status")))throw new AssertionError("Active delivery: "+d);
    }
}
