package io.orderflow.tests;

import org.testng.annotations.*;
import org.testcontainers.containers.PostgreSQLContainer;
import java.sql.*;
import java.nio.file.*;
import java.util.*;
import static org.testng.Assert.*;

/** Database integration checks execute the actual service migrations in a disposable PostgreSQL container. */
public class PersistenceIT {
    private static final Map<String,String> SERVICES=Map.of("ord","order-service","inv","inventory-service","pay","payment-service","del","delivery-service","ntf","notification-service");
    private PostgreSQLContainer<?> pg;
    @BeforeClass(alwaysRun=true) public void setup() throws Exception {
        pg=new PostgreSQLContainer<>("postgres:17.5").withDatabaseName("orderflow_persistence");pg.start();
        Path root=Path.of(System.getProperty("orderflow.project","..")).toAbsolutePath().normalize();
        for(var e:SERVICES.entrySet()){
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());var s=c.createStatement()){
                s.execute("create schema "+e.getKey());s.execute("set search_path to "+e.getKey());
                Path migration=root.resolve("services/"+e.getValue()+"/src/main/resources/db/migration");
                try(var paths=Files.list(migration)){for(var file:paths.filter(p->p.toString().endsWith(".sql")).sorted().toList())s.execute(Files.readString(file));}
            }
        }
    }
    @AfterClass(alwaysRun=true) public void stop(){if(pg!=null)pg.stop();}
    private Connection connection(String schema)throws SQLException {
        if(!SERVICES.containsKey(schema))throw new IllegalArgumentException("Unknown test schema");
        Connection c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
        try(var s=c.createStatement()){s.execute("set search_path to "+schema);}
        return c;
    }
    private int execute(Connection c,String sql,Object... values)throws SQLException {
        try(var p=c.prepareStatement(sql)){for(int i=0;i<values.length;i++)p.setObject(i+1,values[i]);return p.executeUpdate();}
    }
    private long count(Connection c,String sql,Object... values)throws SQLException{
        try(var p=c.prepareStatement(sql)){for(int i=0;i<values.length;i++)p.setObject(i+1,values[i]);try(var r=p.executeQuery()){assertTrue(r.next());return r.getLong(1);}}
    }
    @FunctionalInterface interface DbAction {void run()throws SQLException;}
    private void rejected(String sqlState,DbAction a)throws SQLException{
        try{a.run();fail("Expected database rejection "+sqlState);}catch(SQLException ex){assertEquals(ex.getSQLState(),sqlState);}
    }
    private int order(Connection c,UUID id,String owner,String key,int quantity,long unitPrice)throws SQLException{
        return execute(c,"insert into orders(id,owner,idempotency_key,fingerprint,sku,quantity,unit_price,correlation_id,status,reservation,payment,delivery,cancellation_requested,business_failure) values(?,?,?,?,?,?,?,?,?,?,?,?,false,false)",id,owner,key,"a".repeat(64),"SKU-1",quantity,unitPrice,UUID.randomUUID(),"CREATED","NONE","NONE","NONE");
    }
    private int history(Connection c,UUID order,UUID event,long version)throws SQLException{
        return execute(c,"insert into order_history(order_id,event_id,event_type,status,version) values(?,?,'START','RESERVATION_PENDING',?)",order,event,version);
    }
    private int payment(Connection c,UUID id,long requested,long captured,long refunded,String status)throws SQLException{
        return execute(c,"insert into payments(order_id,requested,captured,refunded,status) values(?,?,?,?,?)",id,requested,captured,refunded,status);
    }
    private int reservation(Connection c,UUID id,int qty,String status)throws SQLException{
        return execute(c,"insert into reservations(order_id,sku,quantity,status) values(?,'SKU-1',?,?)",id,qty,status);
    }
    private int delivery(Connection c,UUID id,int qty,long amount,String status)throws SQLException{
        return execute(c,"insert into deliveries(order_id,correlation_id,sku,quantity,amount,status) values(?,?,'SKU-1',?,?,?)",id,UUID.randomUUID(),qty,amount,status);
    }
    private int notification(Connection c,UUID event,UUID order)throws SQLException{
        return execute(c,"insert into notifications(event_id,order_id,correlation_id,event_type) values(?,?,?,'ORDER_STATUS_PAID')",event,order,UUID.randomUUID());
    }
    @Test(groups="integration") public void I06_idempotencyUniquenessScopedToOwner()throws Exception{
        try(var c=connection("ord")){String key=UUID.randomUUID().toString();assertEquals(order(c,UUID.randomUUID(),"alice",key,1,100),1);assertEquals(order(c,UUID.randomUUID(),"bob",key,1,100),1);assertEquals(count(c,"select count(*) from orders where idempotency_key=?",key),2L);}
    }
    @Test(groups="integration") public void I07_idempotencyConstraintRejectsSecondSameOwner()throws Exception{
        try(var c=connection("ord")){String key=UUID.randomUUID().toString();order(c,UUID.randomUUID(),"alice",key,1,100);rejected("23505",()->order(c,UUID.randomUUID(),"alice",key,1,100));}
    }
    @Test(groups="integration") public void I08_orderHistoryCannotReferenceMissingOrder()throws Exception{
        try(var c=connection("ord")){rejected("23503",()->history(c,UUID.randomUUID(),UUID.randomUUID(),1));}
    }
    @Test(groups="integration") public void I09_orderHistoryEventIdentityUnique()throws Exception{
        try(var c=connection("ord")){UUID a=UUID.randomUUID(),event=UUID.randomUUID();order(c,a,"alice",a.toString(),1,100);history(c,a,event,1);rejected("23505",()->history(c,a,event,2));}
    }
    @Test(groups="integration") public void I10_orderQuantityDatabaseConstraint()throws Exception{
        try(var c=connection("ord")){rejected("23514",()->order(c,UUID.randomUUID(),"alice",UUID.randomUUID().toString(),1001,100));}
    }
    @Test(groups="integration") public void I11_orderPriceDatabaseConstraint()throws Exception{
        try(var c=connection("ord")){rejected("23514",()->order(c,UUID.randomUUID(),"alice",UUID.randomUUID().toString(),1,100000001L));}
    }
    @Test(groups="integration") public void I12_paymentCannotCaptureMoreThanRequested()throws Exception{
        try(var c=connection("pay")){rejected("23514",()->payment(c,UUID.randomUUID(),100,101,0,"CAPTURED"));}
    }
    @Test(groups="integration") public void I13_paymentCannotRefundMoreThanCaptured()throws Exception{
        try(var c=connection("pay")){rejected("23514",()->payment(c,UUID.randomUUID(),100,50,51,"REFUNDED"));}
    }
    @Test(groups="integration") public void I14_paymentCannotUseUnknownState()throws Exception{
        try(var c=connection("pay")){rejected("23514",()->payment(c,UUID.randomUUID(),100,0,0,"UNDEFINED"));}
    }
    @Test(groups="integration") public void I15_paymentHistoryReferencesAuthoritativeLedger()throws Exception{
        try(var c=connection("pay")){rejected("23503",()->execute(c,"insert into payment_history(order_id,event_id,operation,status) values(?,?,'CAPTURE','CAPTURED')",UUID.randomUUID(),UUID.randomUUID()));}
    }
    @Test(groups="integration") public void I16_reservationQuantityPositive()throws Exception{
        try(var c=connection("inv")){rejected("23514",()->reservation(c,UUID.randomUUID(),0,"HELD"));}
    }
    @Test(groups="integration") public void I17_reservationRejectsUnknownState()throws Exception{
        try(var c=connection("inv")){rejected("23514",()->reservation(c,UUID.randomUUID(),1,"UNDEFINED"));}
    }
    @Test(groups="integration") public void I18_reservationOneRecordPerOrder()throws Exception{
        try(var c=connection("inv")){UUID id=UUID.randomUUID();reservation(c,id,1,"HELD");rejected("23505",()->reservation(c,id,1,"RELEASED"));}
    }
    @Test(groups="integration") public void I19_deliveryQuantityPositive()throws Exception{
        try(var c=connection("del")){rejected("23514",()->delivery(c,UUID.randomUUID(),0,100,"READY"));}
    }
    @Test(groups="integration") public void I20_deliveryAmountPositive()throws Exception{
        try(var c=connection("del")){rejected("23514",()->delivery(c,UUID.randomUUID(),1,0,"READY"));}
    }
    @Test(groups="integration") public void I21_deliveryRejectsUnknownState()throws Exception{
        try(var c=connection("del")){rejected("23514",()->delivery(c,UUID.randomUUID(),1,100,"UNDEFINED"));}
    }
    @Test(groups="integration") public void I22_notificationEventIdentityUnique()throws Exception{
        try(var c=connection("ntf")){UUID e=UUID.randomUUID(),o=UUID.randomUUID();notification(c,e,o);rejected("23505",()->notification(c,e,o));}
    }
    @Test(groups="integration") public void I23_orderAndOutboxRollbackTogether()throws Exception{
        UUID order=UUID.randomUUID(),event=UUID.randomUUID();try(var c=connection("ord")){
            c.setAutoCommit(false);order(c,order,"alice",order.toString(),1,100);
            execute(c,"insert into outbox(event_id,topic,aggregate_id,payload) values(?,'orderflow.commands.v1',?,'{}')",event,order);c.rollback();
        }
        try(var c=connection("ord")){assertEquals(count(c,"select count(*) from orders where id=?",order),0L);assertEquals(count(c,"select count(*) from outbox where event_id=?",event),0L);}
    }
    @Test(groups="integration") public void I24_paymentAndOutboxCommitTogether()throws Exception{
        UUID order=UUID.randomUUID(),event=UUID.randomUUID();try(var c=connection("pay")){
            c.setAutoCommit(false);payment(c,order,100,100,0,"CAPTURED");
            execute(c,"insert into outbox(event_id,topic,aggregate_id,payload) values(?,'orderflow.events.v1',?,'{}')",event,order);c.commit();
        }
        try(var c=connection("pay")){assertEquals(count(c,"select count(*) from payments where order_id=?",order),1L);assertEquals(count(c,"select count(*) from outbox where event_id=?",event),1L);}
    }
    @Test(groups="integration") public void I25_deliveryHistoryCannotOutliveRolledBackDelivery()throws Exception{
        UUID id=UUID.randomUUID();try(var c=connection("del")){c.setAutoCommit(false);delivery(c,id,1,100,"READY");execute(c,"insert into delivery_history(order_id,event_id,status) values(?,?,'READY')",id,UUID.randomUUID());c.rollback();}
        try(var c=connection("del")){assertEquals(count(c,"select count(*) from deliveries where order_id=?",id),0L);assertEquals(count(c,"select count(*) from delivery_history where order_id=?",id),0L);}
    }
    @Test(groups="integration") public void I26_notificationInboxRollbackAllowsRedelivery()throws Exception{
        UUID e=UUID.randomUUID(),o=UUID.randomUUID();try(var c=connection("ntf")){c.setAutoCommit(false);execute(c,"insert into inbox(event_id) values(?)",e);notification(c,e,o);c.rollback();}
        try(var c=connection("ntf")){c.setAutoCommit(false);assertEquals(execute(c,"insert into inbox(event_id) values(?) on conflict do nothing",e),1);assertEquals(notification(c,e,o),1);c.commit();}
    }

    private void recovery(Connection c,long offset,UUID event,UUID order,String state,boolean recoverable,int attempts,int manual) throws SQLException {
        execute(c,"insert into dead_letter_recovery(source_topic,source_partition,source_offset,event_id,order_id,message_type,payload,status,recoverable,attempts,manual_requeues,next_attempt_at,last_failure) values('orderflow.commands.v1',0,?,?,?,'RECONCILE','{}',?,?,?,?,now(),'fixture')",
                offset,event,order,state,recoverable,attempts,manual);
    }
    @Test(groups="integration") public void I27_recoverySourceCoordinatesUnique() throws Exception {
        try(var c=connection("pay")){
            recovery(c,1L,UUID.randomUUID(),UUID.randomUUID(),"PENDING",true,0,0);
            rejected("23505",()->recovery(c,1L,UUID.randomUUID(),UUID.randomUUID(),"PENDING",true,0,0));
        }
    }
    @Test(groups="integration") public void I28_invalidEnvelopeCannotBecomePending() throws Exception {
        try(var c=connection("pay")){
            recovery(c,2L,null,null,"QUARANTINED",false,0,0);
            rejected("23514",()->recovery(c,3L,null,null,"PENDING",false,0,0));
        }
    }
    @Test(groups="integration") public void I29_recoveryAttemptLimitEnforcedByDatabase() throws Exception {
        try(var c=connection("pay")){
            rejected("23514",()->recovery(c,4L,UUID.randomUUID(),UUID.randomUUID(),"RUNNING",true,6,0));
        }
    }
    @Test(groups="integration") public void I30_operatorRequeueLimitEnforcedByDatabase() throws Exception {
        try(var c=connection("pay")){
            rejected("23514",()->recovery(c,5L,UUID.randomUUID(),UUID.randomUUID(),"PENDING",true,0,4));
        }
    }
}
