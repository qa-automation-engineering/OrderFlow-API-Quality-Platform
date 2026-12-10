package io.orderflow.tests;
import org.testng.annotations.*;
import java.util.UUID;
public class AuthorizationIT extends LabTest {
    @Test(groups="auth") public void A01_anonymousRead(){anonymous.get("/api/orders").then().statusCode(401);}
    @Test(groups="auth") public void A02_anonymousWrite(){var i=data.ordinary();anonymous.post("/api/orders",i.body(),i.key(),i.correlation()).then().statusCode(401);}
    @Test(groups="auth") public void A03_otherOwnerRead(){var r=ready();bob.get("/api/orders/"+r.id()).then().statusCode(404);}
    @Test(groups="auth") public void A04_otherOwnerCancel(){var r=ready();bob.post("/api/orders/"+r.id()+"/cancel").then().statusCode(404);}
    @Test(groups="auth") public void A05_otherOwnerHistory(){var r=ready();bob.get("/api/orders/"+r.id()+"/history").then().statusCode(404);}
    @Test(groups="auth") public void A06_customerPaymentRestricted(){alice.get("/api/payments/"+UUID.randomUUID()).then().statusCode(403);}
    @Test(groups="auth") public void A07_customerDeliveryRestricted(){alice.post("/api/deliveries/"+UUID.randomUUID()+"/ship").then().statusCode(403);}
    @Test(groups="auth") public void A08_customerReservationRestricted(){alice.get("/api/inventory/reservations/"+UUID.randomUUID()).then().statusCode(403);}
    @Test(groups="auth") public void A09_customerNotificationRestricted(){alice.get("/api/notifications/"+UUID.randomUUID()).then().statusCode(403);}
    @Test(groups="auth") public void A10_opsCustomerApiRestricted(){ops.get("/api/orders").then().statusCode(403);}
}
