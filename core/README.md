# localaze-java

`com.localaze:localaze-java`, the server runtime. Java 17, no dependencies.

It renders every language from one process and many threads. It is built from the catalogs bundled into the service, so it never needs the network to answer. In the background it takes newer releases the update policy and the signature check allow, and follows an environment's rollback. Nothing in it throws: a failure leaves the service on the text it had, and is reported to `onDiagnostic`.

Services rarely use it directly. The [Spring Boot starter](../spring-boot-starter/) configures it, and the generated `Localaze` class is the API a service calls. To use it without Spring, see [Without Spring](../README.md#without-spring) in the main README.

`LocalazeRuntime` is the one entry point. `LocalazeMessages` is public only because generated code lives in the service's package, and is not for services to call.

The behaviour is [`contract/runtime-contract.md`](../contract/runtime-contract.md), sections 13 and 14 above all. Each conformance case there has a test here named by `@Conformance`, and `ConformanceCoverageTest` fails if one is missing.
