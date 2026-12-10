package io.orderflow.inventory;

import io.orderflow.runtime.MessageStore;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.web.server.ResponseStatusException;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import java.time.Duration;
import java.util.Map;
import static org.mockito.Mockito.*;
import static org.testng.Assert.assertEquals;

public class InventoryCatalogTest {
    private static final String SKU = "SKU-1";
    private static final String KEY = "catalog:v1:" + SKU;
    private static final String NAME = "Standard item";
    private EmbeddedDatabase database;
    private InventoryService service;
    private ValueOperations<String, String> cache;

    @BeforeMethod
    @SuppressWarnings("unchecked")
    public void setup() {
        database = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.H2).build();
        JdbcTemplate db = new JdbcTemplate(database);
        db.execute("create table stock(sku varchar(40) primary key, name varchar(100))");
        db.update("insert into stock(sku,name) values (?,?)", SKU, NAME);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        cache = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(cache);
        service = new InventoryService(db, mock(MessageStore.class), redis);
    }

    @AfterMethod(alwaysRun = true)
    public void teardown() {
        if (database != null) {
            database.shutdown();
        }
    }

    @Test
    public void cacheHitDoesNotRepopulate() {
        when(cache.get(KEY)).thenReturn(NAME);
        assertEquals(service.catalog(SKU), Map.of("sku", SKU, "name", NAME));
        verify(cache).get(KEY);
        verifyNoMoreInteractions(cache);
    }

    @Test
    public void cacheMissUsesDatabaseAndPopulatesCache() {
        assertEquals(service.catalog(SKU), Map.of("sku", SKU, "name", NAME));
        verify(cache).set(KEY, NAME, Duration.ofMinutes(10));
    }

    @Test
    public void failedCacheReadUsesDatabaseWithoutSecondCacheAttempt() {
        when(cache.get(KEY)).thenThrow(new DataAccessResourceFailureException("fixture outage"));
        assertEquals(service.catalog(SKU), Map.of("sku", SKU, "name", NAME));
        verify(cache).get(KEY);
        verifyNoMoreInteractions(cache);
    }

    @Test
    public void failedCacheWriteDoesNotDiscardDatabaseResult() {
        doThrow(new DataAccessResourceFailureException("fixture outage"))
                .when(cache).set(KEY, NAME, Duration.ofMinutes(10));
        assertEquals(service.catalog(SKU), Map.of("sku", SKU, "name", NAME));
    }

    @Test(expectedExceptions = ResponseStatusException.class)
    public void absentSkuRemainsAbsentWhenCacheFails() {
        when(cache.get("catalog:v1:ABSENT")).thenThrow(
                new DataAccessResourceFailureException("fixture outage"));
        service.catalog("ABSENT");
    }
}
