/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.davils.kontinuity.circuitbreaker

import com.davils.kontinuity.testing.recordEvents
import com.davils.kontinuity.testing.testEnvironment
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.shouldBe

private const val BROKEN: String = "broken"

class CircuitBreakerFailureTypeTest : FunSpec({
    coroutineTestScope = true

    test("a failure of an anonymous class, which has no simple name on the JVM, is named Throwable") {
        val breaker = circuitBreaker("anonymous", testEnvironment(testCoroutineScheduler.timeSource))
        val log = recordEvents(breaker.events)
        breaker.acquirePermission().onFailure(object : IllegalStateException(BROKEN) {})
        testCoroutineScheduler.runCurrent()
        log.stop()
        log.only<CircuitBreakerEvent.Failed>().single().failureType shouldBe "Throwable"
    }
})
