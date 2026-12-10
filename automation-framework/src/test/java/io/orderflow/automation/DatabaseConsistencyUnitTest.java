package io.orderflow.automation;

import org.testng.annotations.*;
import java.sql.*;
import java.util.*;
import static org.testng.Assert.*;

/** Exercises JDBC mapping against an isolated in-memory relational database. PostgreSQL-specific behavior is tested separately. */
public class DatabaseConsistencyUnitTest {
    private String url;
    private UUID id;
    private DatabaseConsistencyEngine db;
    private final List<String> services=new ArrayList<>();
    @BeforeMethod public void setup() throws Exception {
        url="jdbc:h2:mem:"+UUID.randomUUID()+";DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";
        id=UUID.randomUUID();services.clear();
        db=new DatabaseConsistencyEngine(service->{services.add(service);return DriverManager.getConnection(url);});
        try(Connection c=DriverManager.getConnection(url);Statement s=c.createStatement()){
            s.execute("create table orders(id uuid,status varchar,reservation varchar,payment varchar,delivery varchar,version bigint)");
            s.execute("create table payments(order_id uuid,requested bigint,captured bigint,refunded bigint,status varchar)");
            s.execute("create table reservations(order_id uuid,sku varchar,quantity int,status varchar)");
            s.execute("create table deliveries(order_id uuid,status varchar)");
            s.execute("create table notifications(order_id uuid,event_id uuid)");
            s.execute("create table inbox(event_id uuid)");
            s.execute("create table dead_letter_recovery(order_id uuid,status varchar,attempts int)");
        }
    }
    @AfterMethod(alwaysRun=true) public void cleanup() throws Exception {try(var c=DriverManager.getConnection(url);var s=c.createStatement()){s.execute("drop all objects");}}
    private void update(String sql,Object... values)throws Exception{
        try(var c=DriverManager.getConnection(url);var p=c.prepareStatement(sql)){for(int i=0;i<values.length;i++)p.setObject(i+1,values[i]);p.executeUpdate();}
    }
    private void order(String status)throws Exception{update("insert into orders values(?,?,?,?,?,?)",id,status,"RELEASED","REFUNDED","CANCELLED",7L);}
    private void payment(long captured,long refunded)throws Exception{update("insert into payments values(?,?,?,?,?)",id,100L,captured,refunded,"REFUNDED");}
    private void reservation(String status)throws Exception{update("insert into reservations values(?,?,?,?)",id,"SKU-1",1,status);}
    private void delivery(String status)throws Exception{update("insert into deliveries values(?,?)",id,status);}
    @Test public void reconciledOrderReadsEveryService()throws Exception{
        order("CANCELLED");payment(100,100);reservation("RELEASED");delivery("CANCELLED");
        db.assertCancelled(id);assertEquals(services,List.of("order","payment","inventory","delivery"));
        assertEquals(((Number)db.order(id).get("version")).longValue(),7L);
        assertEquals(db.reservation(id).get("sku"),"SKU-1");
    }
    @Test public void cancellationBeforeReservationIsAllowed()throws Exception{order("CANCELLED");db.assertCancelled(id);assertTrue(db.payment(id).isEmpty());}
    @Test public void rejectedReservationIsTerminal()throws Exception{order("CANCELLED");reservation("REJECTED");db.assertCancelled(id);}
    @Test public void activeOrderRejected()throws Exception{order("FULFILLING");expectThrows(AssertionError.class,()->db.assertCancelled(id));}
    @Test public void activeReservationRejected()throws Exception{order("CANCELLED");reservation("HELD");expectThrows(AssertionError.class,()->db.assertCancelled(id));}
    @Test public void unbalancedLedgerRejected()throws Exception{order("CANCELLED");payment(100,99);expectThrows(AssertionError.class,()->db.assertCancelled(id));}
    @Test public void activeDeliveryRejected()throws Exception{order("CANCELLED");delivery("READY");expectThrows(AssertionError.class,()->db.assertCancelled(id));}
    @Test public void duplicateAggregateRowsRejected()throws Exception{order("CANCELLED");order("CANCELLED");expectThrows(AssertionError.class,()->db.order(id));}
    @Test public void notificationCountsAreMapped()throws Exception{
        UUID event=UUID.randomUUID();update("insert into notifications values(?,?)",id,event);update("insert into notifications values(?,?)",id,event);
        assertEquals(((Number)db.notifications(id).get("count")).longValue(),2L);assertEquals(((Number)db.notifications(id).get("distinct_count")).longValue(),1L);
    }
    @Test public void startupInboxAndRecoveryCountsAreReadOnly() throws Exception {
        update("insert into inbox values(?)",id);
        update("insert into dead_letter_recovery values(?,?,?)",id,"RECOVERED",2);
        update("insert into dead_letter_recovery values(?,?,?)",id,"QUARANTINED",5);
        assertEquals(((Number)db.orderStartInbox(id).get("count")).longValue(),1L);
        var counts=db.recovery("payment",id);
        assertEquals(((Number)counts.get("count")).longValue(),2L);
        assertEquals(((Number)counts.get("recovered_count")).longValue(),1L);
        assertEquals(((Number)counts.get("quarantined_count")).longValue(),1L);
        assertEquals(((Number)counts.get("attempts")).longValue(),7L);
        expectThrows(IllegalArgumentException.class,()->db.recovery("other",id));
    }
    @Test public void connectionFailureRetainsCause(){var failure=new SQLException("disposable fixture unavailable");var engine=new DatabaseConsistencyEngine(service->{throw failure;});assertSame(expectThrows(AssertionError.class,()->engine.order(id)).getCause(),failure);}
}
