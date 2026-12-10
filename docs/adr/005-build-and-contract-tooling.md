# ADR-005: Java 21 and explicit contract layers

Decision: Java 21, Maven reactor, Spring Boot 4.1.3, REST Assured/TestNG, OpenAPI baseline, protobuf and Pact. Rejected: a single untyped HTTP script suite and a monolithic stub application. Consequence: full dependency resolution and integration builds are mandatory before release. Python is used only for auxiliary compatibility and quality tooling. The dependency-free domain verifier is a supplemental check, not a replacement for Maven or Testcontainers.
