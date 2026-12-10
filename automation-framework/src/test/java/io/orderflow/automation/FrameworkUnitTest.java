package io.orderflow.automation;
import org.testng.annotations.*;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import static org.testng.Assert.*;
public class FrameworkUnitTest {
    @Test public void localEnvironment(){assertEquals(new Environment(URI.create("http://127.0.0.1:8080"),"a","b","c","d").base().getPort(),8080);}
    @DataProvider public Object[][] rejectedBases(){return new Object[][]{{"https://127.0.0.1:8080"},{"http://127.0.0.1:8081"},{"http://example.invalid:8080"},{"http://user@localhost:8080"},{"http://localhost:8080/path"}};}
    @Test(dataProvider="rejectedBases",expectedExceptions=IllegalArgumentException.class) public void rejectsNonLabTargets(String uri){new Environment(URI.create(uri),"a","b","c","d");}
    @Test public void deterministicPayload(){var a=new TestDataFactory(42);var b=new TestDataFactory(42);for(int i=0;i<20;i++)assertEquals(a.ordinary().body(),b.ordinary().body());}
    @Test public void uniqueKeys()throws Exception{var f=new TestDataFactory(42);Set<String> keys=ConcurrentHashMap.newKeySet();try(var pool=Executors.newVirtualThreadPerTaskExecutor()){List<Future<?>> tasks=new ArrayList<>();for(int i=0;i<100;i++)tasks.add(pool.submit(()->keys.add(f.key())));for(var t:tasks)t.get();}assertEquals(keys.size(),100);}
    @Test public void amountMinorUnits(){assertEquals(new TestDataFactory(42).order("SKU-1",3,100).amount(),300L);}
}
