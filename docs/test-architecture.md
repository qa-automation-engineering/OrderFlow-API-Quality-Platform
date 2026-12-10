# Test architecture

The pure domain reducer is compiled independently with `javac --release 21`. Its test harness inspects state, commands, monetary and stock invariants, not infrastructure. The Maven TestNG wrapper calls the same suite.

The automation framework builds a separate request specification per call. Tests authenticate as synthetic alice, bob or ops, generate unique run-scoped data, use bounded assertion polling, read Kafka events by aggregate/correlation ID, and query service-specific databases through read-only accounts. API responses and failure classifications are attached to Allure. The runner captures Compose logs before teardown.

Integration suites have one primary category. Smoke is a selection group, not a second counted category. Tests clean up active orders with the public cancellation workflow; shipped orders remain until the disposable environment is destroyed. Fault tests are serialized. No arbitrary remote targets are supported by the framework.

The current API/DB/broker source inventory is 102 scenarios. No actual integrated run exists yet. The framework's unit coverage and full diagnostic trace links are still unverified.
