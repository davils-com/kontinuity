# kontinuity

kontinuity is the resilience library of Davils: circuit breakers, retries, rate limiters, bulkheads, time limiters,
caches, hedges and fallbacks, composed by one policy DSL, for Kotlin on the JVM, on WebAssembly (`wasmJs`) and on
Kotlin/Native. It covers the feature set of resilience4j with suspending calls, `Flow` operators and a Kotlin DSL,
reports through events on [konfetti](https://github.com/davils-com/konfetti) topics and meters and health in
[kollect](https://github.com/davils-com/kollect), and is built on [Kore](https://github.com/davils-com/kore) for use in
critical infrastructure. It is published under the [Apache License 2.0](LICENSE).

| Module | Artifact | What it holds |
|---|---|---|
| `kontinuity-core` | `com.davils:kontinuity-core` | Names, stages, outcomes, rejections, failure and result filters, fallbacks, backoffs, registries and the environment |
| `kontinuity-circuit-breaker` | `com.davils:kontinuity-circuit-breaker` | The circuit breaker with all six states of resilience4j |
| `kontinuity-retry` | `com.davils:kontinuity-retry` | The retry with backoffs, interval functions and a retry budget |
| `kontinuity-rate-limiter` | `com.davils:kontinuity-rate-limiter` | The rate limiter with fixed-window, sliding-window and token-bucket limits |
| `kontinuity-bulkhead` | `com.davils:kontinuity-bulkhead` | The semaphore bulkhead and the dispatcher bulkhead |
| `kontinuity-time-limiter` | `com.davils:kontinuity-time-limiter` | The time limiter with hard and soft timeouts |
| `kontinuity-cache` | `com.davils:kontinuity-cache` | The bounded in-memory cache with single-flight loading |
| `kontinuity-hedge` | `com.davils:kontinuity-hedge` | The hedge for slow calls |
| `kontinuity-adaptive` | `com.davils:kontinuity-adaptive` | Adaptive concurrency limits, priority load shedding and client-side adaptive throttling |
| `kontinuity-policy` | `com.davils:kontinuity-policy` | The `resilience { }` DSL that composes every component |
| `kontinuity-testing` | `com.davils:kontinuity-testing` | Test environments, fault plans, event logs and a saturating service model |
| `kontinuity-bom` | `com.davils:kontinuity-bom` | The bill of materials of every module |

kontinuity is a Kotlin Multiplatform library for `jvm`, `wasmJs`, `linuxX64`, `macosArm64` and `mingwX64`, written for
Kotlin 2.5 or newer. On the JVM it requires JDK 25; every module is a named Java module, such as
`com.davils.kontinuity.circuitbreaker`. On Wasm it is tested under Node.js. On the JVM and on the native targets the
components are shared by real threads; blocking calls and `CompletionStage` interop are offered on the JVM only.

## Installation

kontinuity is published to the Davils repository, not to Maven Central. Declare it for the `com.davils` group only:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://repo.davils.com/releases") }
            filter { includeGroupAndSubgroups("com.davils") }
        }
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts
dependencies {
    implementation(platform("com.davils:kontinuity-bom:3.1.0"))
    implementation("com.davils:kontinuity-policy")
    testImplementation("com.davils:kontinuity-testing")
}
```

A Maven build names the JVM artifacts directly, such as `com.davils:kontinuity-policy-jvm`; the BOM manages their
versions as well:

```xml
<!-- pom.xml -->
<repositories>
    <repository>
        <id>davils</id>
        <url>https://repo.davils.com/releases</url>
    </repository>
</repositories>

<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>com.davils</groupId>
            <artifactId>kontinuity-bom</artifactId>
            <version>3.1.0</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>

<dependencies>
    <dependency>
        <groupId>com.davils</groupId>
        <artifactId>kontinuity-policy-jvm</artifactId>
    </dependency>
</dependencies>
```

## A short tour

```kotlin
val environment = environment {
    events(bus)
    meters(meterRegistry)
    scope(applicationScope)
}

val breaker = circuitBreaker("payments", environment) {
    failureRateThreshold = 30.0
    slidingWindow = countBased(50)
    minimumNumberOfCalls = 50
    failures { ignore<InvalidCardException>() }
}

val payments = resilience("payments.charge", environment) {
    retry(retry("payments.retry", environment) {
        maxAttempts = 3
        backoff = exponential(initial = 200.milliseconds).jittered(Jitter.Full)
    })
    circuitBreaker(breaker)
    bulkhead(bulkhead("payments.seats", environment) { maxConcurrentCalls = 32 })
    timeLimiter(timeLimiter("payments.timeout", environment) { timeout = 2.seconds })
}

val receipt = payments.execute { paymentClient.charge(order) }
```

Every component is a `Stage` and works on its own, too: `breaker { call() }`, `retry.decorate { call() }` or
`flow.circuitBreaker(breaker)`. A refusal of a component throws a `CallRejectedException`; no component counts the
refusal of another as a failure, so a full bulkhead never opens a circuit breaker. Registries such as
`circuitBreakerRegistry { defaults { }; config("strict") { } }` hold named instances with configurations that inherit
from each other.

## Overload protection

`kontinuity-adaptive` protects a service from more calls than it can handle and a client from calling a service that
is already overloaded:

```kotlin
val admission = concurrencyLimiter("api", environment) {
    algorithm = gradient2Limit(initial = 64, min = 16, max = 1024)
}

val permit = admission.tryAcquire(Criticality.Sheddable) ?: return overloaded()
try {
    val reply = handle(request)
    permit.succeeded(handlerTime)
    return reply
} finally {
    permit.ignored()
}

val throttle = adaptiveThrottle("payments.client", environment) { multiplier = 2.0 }
val receipt = throttle.execute(Criticality.Critical) { paymentClient.charge(order) }
```

A `ConcurrencyLimiter` admits calls without a lock while the calls in flight stay below `limit × share` of their
`Criticality` of Kore, so sheddable calls are refused first, and finds its limit from the latency and the drops of
its calls with `gradient2Limit`, `aimdLimit`, `vegasLimit` or a `fixedLimit`. An `AdaptiveThrottle` rejects calls
locally with the probability of Google's "Handling Overload", `max(0, (requests - K × accepts) / (requests + 1))`. A
retry with `remaining = { deadline.remaining() }` skips a retry whose wait would outlive the call.

## Logging

kontinuity logs through `com.davils:kore-kheck`, the logging API of [Kore](https://github.com/davils-com/kore), and
nothing else; the application takes the logger from its own [kheck](https://github.com/davils-com/kheck) engine.
Logging is off by default; an application turns it on once, in the `logging { }` block of its environment:

```kotlin
val environment = environment {
    logging {
        logger = engine.logger("resilience")
        failures = FailureLogging.Type
    }
}
```

| Option | Default | Meaning |
|---|---|---|
| `logger` | `Logger.None` | The logger every instance and registry of the environment writes to |
| `failures` | `FailureLogging.Type` | `Type` shows a failure as its simple type name in `error.type`; `Full` adds the failure itself as the cause |

Every instance writes to a child of that logger named after its kind, such as `resilience.circuit_breaker` or
`resilience.rate_limiter`, and registries to `resilience.registry`. A child is made once per environment, at the first
record of its kind, never per instance; creating an instance asks the logger nothing. A child the logger fails to make
is asked for again at the next record of its kind, and every failure counts in `Environment.loggingFailures`.

| Level | Record |
|---|---|
| `Warn` | A circuit breaker opens or is forced open, its failure or slow call rate reaches its threshold, a keyed rate limiter is full of keys in use, a time limiter refuses a call because its detached calls are at their limit, a detached call fails, a load of a cache fails, a registry is full, a callback fails and is contained |
| `Info` | A circuit breaker closes, turns half-open or is reset, the limits of a rate limiter or a bulkhead change, a cache is cleared |
| `Debug` | A sweep removes expired entries of a cache, a cache serves a stale value, an instance is added to, removed from or replaced in a registry |

A successful or failed call, and a call that a breaker, a limit or a bulkhead refuses, writes nothing on its own, so
the hot paths ask the logger nothing and allocate nothing for it. Records that a caller or a callback can cause on
every call, the refusals of a time limiter and of a full keyed rate limiter among them, are bounded: a failing
callback (filter, entropy, interval function, discard hook, weigher, lifetime, opening filter) is logged once per
callback, kind and instance name, a full keyed rate limiter and a full registry once each, and a failure or slow call
rate of a circuit breaker over its threshold, a failed load, a stale value, a refusal of detached calls and a failed
detached call only at their 1st, 2nd, 4th, 8th and later occurrences that are a power of two, with the count in
`kontinuity.occurrences`. A transition of a circuit breaker is logged each time, because the breaker bounds its own
transitions: it leaves the open state only after `waitInOpenState`, so callers cannot make it flap faster than that.
The environment keeps these counts by kind, record and instance name, so an application that makes a new instance per
call, such as a time limiter, still gets one bounded series of records per name; it tracks at most
`ResilienceLogging.MAXIMUM_TRACKED_INSTANCES` names, and every further name shares one count per kind and record. With
logging off, an instance allocates nothing for logging but its log itself.

Every record has a constant sentence as its message and the name of its instance in `kontinuity.instance`; other keys
start with `kontinuity.` too, such as `kontinuity.circuit_breaker.from`, except `error.type`. A transition of a
circuit breaker carries its `kontinuity.generation`, which grows with every transition of the breaker, so records that
two threads wrote out of order can be put back in order. A record never shows a cache key or value, a result, or the
message of a failure; `error.type` is cut to `MAXIMUM_TYPE_LENGTH` characters, and only `FailureLogging.Full` hands
the failure to the logger, which bounds it as it bounds every cause.

kontinuity never logs under a lock of its own. A logger that throws, even a cancellation, never changes a call and is
counted in `Environment.loggingFailures`; only a `VirtualMachineError` or an `InterruptedException` of the logger
passes to the caller, as everywhere kontinuity contains foreign code, and the permit or trial the call held is given
back first; a record written while the same thread is inside a logger of kontinuity already, of any environment, such
as by a logger that calls an instance, is skipped and counted in `Environment.loggingSkipped`. The guard is one per
thread: a logger that hands its records to another thread, which then calls an instance, is outside it and must not
call back into kontinuity synchronously from there. An environment built from a base keeps the logging of its base;
its own `logging` block starts from that and changes only what it sets. kheck itself uses kontinuity for the
resilience of its sinks and keeps the logging of those internal instances off, so that a sink never logs about itself.

## Security

kontinuity assumes that the failures, results and timing of protected calls, the names of instances and the keys of a
cache may come from an attacker. Every structure is bounded by limits with hard ceilings, every wait has a timeout,
every call is counted exactly once, foreign code runs contained, and events and messages show only names, numbers and
type names. [SECURITY.md](SECURITY.md) describes the threat model and how to report a vulnerability.

## Building

```bash
./gradlew check
```

It needs JDK 25 and network access. [AGENTS.md](AGENTS.md) holds the rules every change follows and
[CONTRIBUTING.md](CONTRIBUTING.md) how a change gets in.

## License

Copyright 2026 Davils. Licensed under the [Apache License, Version 2.0](LICENSE).
