FROM maven:3.9.9-eclipse-temurin-21@sha256:3a4ab3276a087bf276f79cae96b1af04f53731bec53fb2e651aca79e4b10211e AS build
# The official wrapper validates the pinned ZIP checksum. Without unzip it selects TAR.GZ.
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
WORKDIR /src
COPY . .
RUN ./mvnw -B -ntp -pl services/order-service,services/inventory-service,services/payment-service,services/delivery-service,services/notification-service -am package -DskipTests
FROM eclipse-temurin:21-jre-jammy@sha256:a1f290685211bdddc1bae17d9de360807e6e2c21db84111d9420416786905e9c
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* && groupadd -r orderflow && useradd --no-log-init -r -g orderflow orderflow
WORKDIR /app
COPY --from=build /src/services/order-service/target/order-service-0.1.0-SNAPSHOT.jar /app/order.jar
COPY --from=build /src/services/inventory-service/target/inventory-service-0.1.0-SNAPSHOT.jar /app/inventory.jar
COPY --from=build /src/services/payment-service/target/payment-service-0.1.0-SNAPSHOT.jar /app/payment.jar
COPY --from=build /src/services/delivery-service/target/delivery-service-0.1.0-SNAPSHOT.jar /app/delivery.jar
COPY --from=build /src/services/notification-service/target/notification-service-0.1.0-SNAPSHOT.jar /app/notification.jar
USER orderflow
EXPOSE 8080
ENTRYPOINT ["sh","-c","exec java -XX:MaxRAMPercentage=65 -jar /app/${SERVICE:?required service}.jar"]
