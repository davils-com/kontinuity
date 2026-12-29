# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 3.1.0 - 2026-12-29

### Changed

- **The Java module `com.davils.kontinuity.core` exports `com.davils.kontinuity.core.telemetry` to the modules of
  kontinuity only.** Every declaration of the package is `@DavilsInternal` and has no public contract. Code on the
  module path that used it anyway no longer compiles or runs: take `SecureEntropy`, `nextFraction` and `guard` from
  `com.davils:kore-core` instead, and pass `Entropy(SecureEntropy::nextLong)` where the `Entropy` of konfetti is asked
  for. Nothing changes on the class path
  ([#2](https://github.com/davils-com/kontinuity/issues/2)).
- **kontinuity builds on Kore 3.5.0, konfetti 2.1.2, kollect 3.1.0, Kreate 5.12.2 and the pipeline of kotlin-workflow
  2.2.0.** The JVM variants of every module now declare `org.gradle.jvm.version` 25, so Gradle refuses kontinuity on an
  older JDK when it resolves the dependencies and not at run time.

### Fixed

- **`kontinuity-bom` manages the `-jvm` artifact of every module**, such as `com.davils:kontinuity-policy-jvm`, so a
  Maven build that imports it needs no version of its own for them
  ([#1](https://github.com/davils-com/kontinuity/issues/1)).
- **The documentation says what kontinuity does.** The circuit breaker of the README passes its own validation, the
  declarations of `KeyedRateLimiter` name 1.2.0 as their first version, the KDoc of `Bulkhead`, `ConcurrencyLimiter` and
  `AdaptiveThrottle` covers the native targets, and that of `CallRejectedException` says that a retry never repeats a
  rejection. The deprecated `Guard` and `guard()` are still part of 3.x, unlike the entry of 1.1.0 said
  ([#3](https://github.com/davils-com/kontinuity/issues/3)).

## 3.0.0 - 2026-12-11

### Added

- **Kotlin/Native.** Every module is published for `linuxX64`, `macosArm64` and `mingwX64` besides `jvm` and `wasmJs`.
  The striped counters of the logging count with an `AtomicLong` of `kotlin.concurrent.atomics` on native, the flag that
  tells whether a thread is inside a logger of kontinuity is thread-local as on the JVM, and the guards of Kore are
  reentrant locks there, because native code runs on real threads. The race tests of every component run once for the
  JVM and native, on the threads of `Dispatchers.Default`, and check the accounting, the limits and the permits of every
  component under eight concurrent callers. Blocking calls and `CompletionStage` interop stay on the JVM.

### Changed

- **Breaking: `Transport.guarded` guards the transport of kollect-otlp.** kollect 3.0.0 moved its OTLP exporter out of
  `kollect-core` into `com.davils:kollect-otlp`, so `Transport.guarded(policy)` of `kontinuity-policy` takes and returns
  a `com.davils.kollect.otlp.export.Transport` and answers with a `com.davils.kollect.otlp.export.Delivery`.
  `kontinuity-policy` depends on `kollect-otlp` as an API, and its Java module `com.davils.kontinuity.policy` requires
  `com.davils.kollect.otlp` transitively. Every other module keeps `kollect-core`; the behaviour of the guarded
  transport is that of 2.0.0.
- **kontinuity is built with Kotlin 2.5.0** and compiled with language version 2.5, which the progressive mode requires
  of the newest compiler, and API version 2.4, so it needs Kotlin 2.5 or newer; an exhaustive `when` compiles to the
  fallback the coverage engine filters instead of a call to `throwNoWhenBranchMatchedException`. It ships with Kore
  3.4.1, konfetti 2.1.1, kollect 3.0.0 and kotlinx-coroutines 1.11.0, is built with Kreate 5.10.0 and Gradle 9.9.4, and
  the pipeline runs kotlin-workflow 2.0.3, with macOS as an optional runner on `develop`. The Wasm tests run on Node.js
  24.22.1, the default of Kotlin 2.5.0, verified against the `SHASUMS256.txt` of Node.js for every platform.
- **The code is free of the new warnings of Kotlin 2.5.0 and of the IDE.** The counters of the components grow with `+=`
  and `-=` instead of discarding the result of an atomic, positional destructurings are written in square brackets, such
  as `val [generation, state] = machine.tryAcquire()`, and the criticality of a `LimiterPermit` and a `ThrottlePermit`
  is a property of its constructor. The tests keep their mutable state out of the initializers of their specs, which
  Kotlin 2.5.0 reports as never written ([KT-90674](https://youtrack.jetbrains.com/issue/KT-90674)).

### Migration

- `Transport.guarded` moved with the transport of kollect: `kontinuity-policy` brings `com.davils:kollect-otlp` 3.0.0
  along, so change the imports `com.davils.kollect.core.export.Transport` and `com.davils.kollect.core.export.Delivery`
  → `com.davils.kollect.otlp.export.Transport` and `com.davils.kollect.otlp.export.Delivery`. An application that uses
  kontinuity together with Kore, konfetti or kollect moves to Kore 3.4.1, konfetti 2.1.1 and kollect 3.0.0 as well.

## 2.0.0 - 2026-12-06

### Changed

- **Breaking: the logging API moved from kheck-api to kore-kheck.** `kontinuity-core` depends on
  `com.davils:kore-kheck` of Kore 3.2.0 instead of `com.davils:kheck-api` 2.0.0, so `ResilienceLogging.logger` and
  `ResilienceLoggingBuilder.logger` take a `com.davils.kore.kheck.Logger`, and `RecordingLogger` and `LoggedRecord` of
  `kontinuity-testing` implement and carry the types of `com.davils.kore.kheck`. Its Java module
  `com.davils.kontinuity.core` requires `com.davils.kore.kheck` transitively instead of `com.davils.kheck.api`. The
  records, levels, fields and child loggers are those of 1.4.0.
- **kontinuity builds on Kore 3.2.0, konfetti 2.0.0 and kollect 2.0.0**, which log through kore-kheck as well.
- **kontinuity takes part in local development with Kreate 5.7.1.** A build of Kore, konfetti or kollect installed
  with `kreateLocalPublish` on the same machine replaces the release; the pipeline runs kotlin-workflow 1.2.2, which
  removes the trust rule for local builds before every CI build.

### Migration

- The logging API moved from kheck-api to kore-kheck: replace the dependency `com.davils:kheck-api` with
  `com.davils:kore-kheck` 3.2.0 or later and the imports `com.davils.kheck.api` → `com.davils.kore.kheck`. A logger
  from kheck 3.0.0 or later implements this API. An application that uses kontinuity together with konfetti or
  kollect moves to konfetti 2.0.0 and kollect 2.0.0 as well.

## 1.4.0 - 2026-12-04

### Added

- **`kontinuity-adaptive`, a new module for overload protection.** `concurrencyLimiter("api") { }` is a `Stage` that
  admits calls with `tryAcquire(criticality)` by compare-and-set, without a lock and without ever waiting, while the
  calls in flight stay below `limit × share` of the `Criticality` of Kore 3.1.0. `CriticalityShares` default to 1.25
  for critical-plus, 1.0 for critical, 0.9 for sheddable-plus and 0.75 for sheddable, never fall as the criticality
  rises and let every class in while nothing is in flight. A `LimiterPermit` ends once with `succeeded(latency)`,
  `dropped()` or `ignored()`; the latencies and drops of a window (100 milliseconds and 10 latencies by default) go to
  the `LimitAlgorithm` under Kore's `guard`, without a timer: `fixedLimit`, `aimdLimit`, `vegasLimit` or
  `gradient2Limit` (the default: tolerance 1.5, smoothing 0.2, a long window of 600 windows and a square-root
  `Headroom`). The limit always stays within the bounds of its algorithm, which never exceed 100,000. `execute` counts
  a result as a latency, a failure that `drops` records (by default a `CallTimeoutException`) or that another component
  refused as a drop, and every other failure and the cancellation of the caller as ignored. A refusal is a
  `ConcurrencyLimitExceededException`. `limit`, `inFlight`, `snapshot()`, the events `Rejected` and `LimitChanged` on
  the topic `kontinuity.concurrency-limiter`, the meters `kontinuity.concurrency_limiter.calls`, `.limit`,
  `.in_flight` and `.latency`, and a record at debug level for every new limit.
- **`adaptiveThrottle("payments") { }`, the client-side adaptive throttling of Google's "Handling Overload".** It
  rejects a call locally with the probability `max(0, (requests - K × accepts) / (requests + 1))`, K 2.0 by default,
  over a window of two minutes in 10 buckets on the time source of the environment, and draws from the entropy of the
  environment, secure randomness by default. Local rejections count as requests; a critical-plus call is never
  rejected locally but is counted. A `ThrottlePermit` ends once with `accepted()`, `rejected()` or `ignored()`;
  `execute` counts a failure that `rejections` records (by default a `CallTimeoutException`) or that another component
  refused as rejected and every other outcome as accepted. A local rejection is a `ThrottledException`. The events
  `Throttled`, `Started` and `Stopped` on the topic `kontinuity.throttle`, the meters `kontinuity.throttle.calls` and
  `kontinuity.throttle.probability`, and records of the start and the end of throttling.
- **`ResilienceKind.ConcurrencyLimiter` and `ResilienceKind.Throttle`**, with their child loggers
  `concurrency_limiter` and `throttle`.
- **`RetryConfig.remaining`.** A supplier of the time that remains for the whole call, such as the time left to its
  deadline: a retry whose wait reaches it is not made, a `RetryEvent.Abandoned` is emitted and the call ends with its
  last failure or result, without spending the retry budget. A supplier that answers null lets the retry go on; a
  failing one is contained and logged once as `Callback.Remaining`. `executeBlocking` never asks it.
- **`EnvironmentBuilder.entropy(source)` takes an `Entropy` of Kore**, such as one an application shares with every
  Davils library: an entropy of konfetti is taken as it is, `SecureEntropy` of Kore becomes the default and any other
  source is wrapped.
- **`SaturatingService` in `kontinuity-testing`**, a queue model with a capacity, a base latency and a bounded queue
  that sheds with a `ServiceSaturatedException`, for convergence tests of adaptive limits in virtual time.

### Changed

- **kontinuity builds on Kore 3.1.0.**
- **A retry now computes the wait before the next attempt before it asks its budget**, so an interval function also
  runs for a retry the budget then denies; the outcome of the call is unchanged.

## 1.3.0 - 2026-12-03

### Added

- **Structured logging to a kheck logger.** `environment { logging { logger = engine.logger("resilience") } }` makes
  every instance and registry of the environment write records through `kheck-api` to a child logger per kind, such as
  `resilience.circuit_breaker`: transitions of a circuit breaker with their `kontinuity.generation`, its resets and
  its rates over their thresholds, changed limits of a rate limiter and a bulkhead, a full keyed rate limiter, refused
  and failed detached calls of a time limiter, cleared, swept and failed loads of a cache and stale values it served,
  additions, removals, replacements and a full limit of a registry, and every contained failure of a callback, those
  of the limiters of a keyed rate limiter once through the keyed limiter itself. Logging is off by default
  (`Logger.None`), calls that succeed or fail and calls that a breaker, a limit or a bulkhead refuses write nothing,
  except the bounded records of a call that a time limiter refuses because its detached calls are at their limit and
  of a new key that a full keyed rate limiter refuses, and no record is written under a lock. `FailureLogging.Type`
  (the default) shows a failure by its simple type name only, `FailureLogging.Full` adds the failure as the cause.
  Records that can repeat on every call are bounded: once per kind and instance name, or only at the occurrences that
  are a power of two, counted by the environment for at most `ResilienceLogging.MAXIMUM_TRACKED_INSTANCES` names, so
  instances made per call stay bounded, too. `Environment.logging`, `Environment.loggingFailures` and
  `Environment.loggingSkipped` show the settings, the failures of the logger and the records skipped because a logger
  called back into kontinuity. An environment built from a base keeps the logging of its base, and a `logging` block
  of its own changes only what it sets.
- **`RecordingLogger` in `kontinuity-testing`**, a kheck logger that keeps every record as a `LoggedRecord`, can fail
  on purpose and can call back on every record, to test what an application logs through kontinuity.

### Changed

- **kontinuity builds on Kore 3.0.0, Konfetti 1.2.1 and Kollect 1.2.1.** Kore 3.0.0 removed `contained`; foreign code
  that cannot suspend, such as a filter, an interval function, a weigher, a lifetime, a discard hook, the entropy or
  the `toString` of a cache key, now runs inside `isolated` of Kore.
- **`kheck-api` becomes an `api` dependency of `kontinuity-core`, and Kore 3.0.0 arrives transitively.** Every
  consumer of kontinuity now sees `kheck-api` on its compile class path, and a build that resolved Kore 2.x through
  kontinuity resolves Kore 3.0.0, which removed `contained`. Code compiled against Kore 2.x that inlined `contained`
  still links on the JVM, because the `containedFailure` it calls stays in Kore 3.0.0; source that calls `contained`
  moves to `isolated` or `attempted` when it is compiled again.

### Fixed

- **A cancellation that a callback throws no longer ends the calling coroutine.** A failure filter, a result filter,
  an opening filter, a drain rule, an interval function, a discard hook, a weigher, a lifetime, the entropy, the
  `toString` of a cache key, a dispatcher asked for a limit and a blocking loader of a cache that throw a
  `CancellationException` fail as that callback, with an `IllegalStateException` whose cause is the cancellation:
  the call is counted as the callback decides, and the caller keeps running instead of being cancelled silently.
- **`executeCompletionStage` releases its permit when the start of the call fails fatally.** A cancellation or a
  failure of the platform, such as a `StackOverflowError`, that the block throws before it returns its stage used to
  keep the permit of the circuit breaker, which left a half-open breaker without that trial.
- **The gauge `kontinuity.circuit_breaker.state` shows the newest state.** Two transitions that two threads reported
  out of order could leave the gauge at the older state until the next transition; a transition now sets it only if
  it is newer than the one the gauge shows.
- **`KeyedRateLimiter.execute` applies the drain rules of its configuration.** A failure that `drainOnFailures`
  records or a result that `drainOnResults` accepts used to leave the limit of the key untouched; it now drains the
  remaining permits of that key for the current period, as `RateLimiter.execute` does.

## 1.2.1 - 2026-12-02

### Changed

- **kontinuity builds on Kore 2.5.2, Konfetti 1.1.3, Kollect 1.1.2, Kreate 5.6.3 and Gradle 9.9.3**, and its pipeline
  runs on kotlin-workflow 1.1.4. The new Kore, Konfetti and Kollect releases keep their API; nothing kontinuity
  permits, refuses or reports changes.
- **The code and the tests are free of IDE inspection warnings.** The API and the behaviour of every module are
  unchanged from 1.2.0.

## 1.2.0 - 2026-11-27

### Added

- **`KeyedRateLimiter`, a rate limiter per key.** `keyedRateLimiter<K>(name, maxKeys, idleTimeout, environment)`
  gives every key, such as a principal or the address of a client, a rate limiter of its own. Keys live in an
  `OrderedMap` of Kore, found by comparison and never by hash code; a key idle for `idleTimeout`, which is never
  shorter than the refresh period of the limit, is forgotten once the limiter is full, and a new key that finds it
  full of keys in use is refused with `RequestNotPermittedException`, so a flood of keys fails closed. Its telemetry
  is the counter `kontinuity.keyed_rate_limiter.calls` and the gauge `kontinuity.keyed_rate_limiter.keys`, without a
  time series per key.
- **A guarded transport for the metric exporter of kollect.** `Transport.guarded(policy)` sends every OTLP request
  through a policy, such as a circuit breaker and a rate limiter; a request a stage refuses becomes
  `Delivery.Throttled`, so the exporter keeps it and no point is lost.

## 1.1.0 - 2026-11-26

kontinuity is a direct dependency of the libraries that need resilience: the connect retry of Konnect, the response
cache of krypt-ocsp and the reconnections of kapi build on it.

### Changed

- **`SecureEntropy` draws from `SecureEntropy` of Kore.** The default entropy reads `SecureRandom` on the JVM and
  `crypto.getRandomValues` on Wasm instead of the random bits of version 4 UUIDs.
- **The backoffs compute their delays with Kore 2.5.0.** The exponential growth and the full, equal, proportional and
  decorrelated jitter are the shared arithmetic of Kore; the delays are unchanged.
- **Events reach the bus through the `Emitter` of konfetti 1.1.0.** A bus that declares the topic of an instance for
  another event type no longer fails the instance; its events then reach the flow of the instance only.
- **Built with Kreate 5.5.2 and Gradle 9.9.2 on Kore 2.5.0, konfetti 1.1.0 and kollect 1.1.0**, with the version
  floors of the build tools raised.

### Deprecated

- **`Guard` and `guard()` of `com.davils.kontinuity.core.telemetry`.** Every module uses the guard of Kore,
  `com.davils.kore.core.concurrency.guard`; the deprecated declarations delegate to it.

## 1.0.0 - 2026-11-21

The first version of kontinuity: the resilience library of Davils as an open source library under the Apache License
2.0, for Kotlin on the JVM and on `wasmJs`, built with Kreate 5.4.1 on Kore 2.3.2, konfetti 1.0.0 and kollect 1.0.0 and
published to `https://repo.davils.com`. The code comes from the resilience library of an internal Davils project, is
hardened for critical infrastructure on the way and covers the feature set of resilience4j.

### Added

- **The build** of kontinuity with Kreate 5.4.1: one module per component and a bill of materials, one convention
  plugin per concern, strict dependency locking and verification, Detekt with every rule over main and test sources,
  Kover at 97 %, the API and semver check, Trivy, the standards audit and the assurance gate.
- **The core**: instance names checked by a grammar, stages with an operator form, `attempt`, decorators and a `Flow`
  operator, `CallRejectedException` as the base of every refusal, failure and result filters chosen by reified type,
  fallbacks chosen by the type of the failure, fixed and exponential backoffs with full, equal, decorrelated and
  proportional jitter, registries with default and named configurations that inherit from each other, and the
  environment that connects every instance to time, randomness, konfetti events, kollect meters, a tracer and the
  caller's scope.
- **The circuit breaker** with the closed, open, half-open, disabled, forced-open and metrics-only states,
  count-based and time-based windows, failure and slow-call rates, a growing wait in the open state, an automatic
  transition on the caller's scope, a bounded half-open state, opening failures and results, manual permits, health
  indicators and blocking and `CompletionStage` interop on the JVM.
- **The retry** with bounded attempts, backoffs, interval functions by failure and result, retries on results, a
  failure after exhausted attempts, a disposal hook for discarded results and a retry budget shared between retries.
- **The rate limiter** with fixed-window, sliding-window and token-bucket algorithms, bounded waits and queues,
  reservations, runtime changes of the limit and the timeout, and draining on failures and results.
- **The bulkheads**: a fair semaphore bulkhead that can be resized at runtime and a dispatcher bulkhead with a bounded
  queue on a dispatcher of the caller, the counterpart of the thread pool bulkhead of resilience4j.
- **The time limiter** with hard and soft timeouts, bounded detached work and future and blocking interop on the JVM.
- **The cache** with LRU, LFU and FIFO eviction in constant time, size and weight bounds, expiry after write, after
  access and per entry, single-flight loading, stale values on failure and a reaper on the caller's scope.
- **The hedge** with fixed and latency-percentile delays and a bounded number of hedged attempts.
- **The policy** that composes every component in a fixed, documented order, with fallbacks and caches around it,
  tracing, events and meters.
- **Test support** with test environments on virtual time, fault plans, counting and refusing stages and event logs.

### Security

- Every count, duration, queue and cache is bounded by limits with hard ceilings that no configuration exceeds.
- Every call is counted exactly once, and the rejection of one component is never a failure of another.
- Predicates, fallbacks, interval functions, loaders, weighers and the entropy run contained.
- Events, meters and messages show instance names, numbers and the simple type names of failures only; cache keys
  only when a cache opts in.
- Jitter and hedging use secure randomness by default.
