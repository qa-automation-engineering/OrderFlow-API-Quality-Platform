package io.orderflow.tests;
import org.testng.annotations.*;
import org.testcontainers.containers.PostgreSQLContainer;
import java.sql.*;
import java.nio.file.*;
import java.util.UUID;
import static org.testng.Assert.*;
/** Real PostgreSQL schema verification in a disposable isolated Testcontainer. */
public class TransportStoreIT {
    private PostgreSQLContainer<?> pg;
    @BeforeClass(alwaysRun=true) public void setup() throws Exception {
        pg=new PostgreSQLContainer<>("postgres:17.5").withDatabaseName("orderflow_store");pg.start();
        Path root=Path.of(System.getProperty("orderflow.project","..")).toAbsolutePath().normalize();
        try(Connection c=connection();Statement s=c.createStatement()){
            s.execute(Files.readString(root.resolve("services/inventory-service/src/main/resources/db/migration/V1__message_infrastructure.sql")));
            s.execute(Files.readString(root.resolve("services/inventory-service/src/main/resources/db/migration/V2__inventory.sql")));
        }
    }
    @AfterClass(alwaysRun=true) public void stop(){if(pg!=null)pg.stop();}
    private Connection connection() throws SQLException{return DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());}
    private int insertInbox(Connection c,UUID id)throws SQLException{try(var p=c.prepareStatement("insert into inbox(event_id) values (?) on conflict do nothing")){p.setObject(1,id);return p.executeUpdate();}}
    private int insertOutbox(Connection c,UUID id)throws SQLException{try(var p=c.prepareStatement("insert into outbox(event_id,topic,aggregate_id,payload) values (?, 'orderflow.events.v1', ?, '{}')")){p.setObject(1,id);p.setObject(2,id);return p.executeUpdate();}}
    @Test(groups="integration") public void T01_inboxRejectsDuplicateTransportId()throws Exception{try(var c=connection()){UUID id=UUID.randomUUID();assertEquals(insertInbox(c,id),1);assertEquals(insertInbox(c,id),0);}}
    @Test(groups="integration") public void T02_atomicRollbackInboxOutbox()throws Exception{UUID id=UUID.randomUUID();try(var c=connection()){c.setAutoCommit(false);insertInbox(c,id);insertOutbox(c,id);c.rollback();}try(var c=connection()){assertEquals(insertInbox(c,id),1);assertEquals(insertOutbox(c,id),1);}}
    @Test(groups="integration") public void T03_outboxLogicalEventUnique()throws Exception{try(var c=connection()){UUID id=UUID.randomUUID();insertOutbox(c,id);try{insertOutbox(c,id);fail("Duplicate logical event accepted");}catch(SQLException ex){assertEquals(ex.getSQLState(),"23505");}}}
    @Test(groups="integration") public void T04_databaseStockConstraint()throws Exception{try(var c=connection();var s=c.prepareStatement("update stock set available=-1 where sku='SKU-1'")){try{s.executeUpdate();fail("Negative stock accepted");}catch(SQLException ex){assertEquals(ex.getSQLState(),"23514");}}}
}
