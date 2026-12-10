package io.orderflow.domain;
import java.nio.file.Path;
import org.testng.annotations.Test;
import static org.testng.Assert.assertEquals;
public class DomainVerificationTest {
    @Test public void domainSuite() throws Exception { assertEquals(DomainVerification.run(Path.of("target/domain-tests.xml")),0); }
}
