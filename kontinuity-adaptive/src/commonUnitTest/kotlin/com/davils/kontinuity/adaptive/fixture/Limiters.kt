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

package com.davils.kontinuity.adaptive.fixture

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.adaptive.AdaptiveThrottle
import com.davils.kontinuity.adaptive.AdaptiveThrottleConfigBuilder
import com.davils.kontinuity.adaptive.ConcurrencyLimiter
import com.davils.kontinuity.adaptive.ConcurrencyLimiterConfigBuilder
import com.davils.kontinuity.adaptive.ThrottlePermit
import com.davils.kontinuity.adaptive.adaptiveThrottle
import com.davils.kontinuity.adaptive.concurrencyLimiter
import com.davils.kontinuity.adaptive.fixedLimit
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.EnvironmentBuilder
import com.davils.kontinuity.testing.testEnvironment
import com.davils.kore.core.concurrency.Criticality
import io.kotest.core.test.TestScope
import io.kotest.core.test.testCoroutineScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext

internal const val LIMITER: String = "api"
internal const val THROTTLE: String = "payments"
internal const val LIMIT: Int = 20
internal const val BROKEN: String = "broken call"

internal val ALWAYS_REJECT: Entropy = Entropy { 0L }
internal val NEVER_REJECT: Entropy = Entropy { -1L }

internal fun TestScope.virtualEnvironment(configure: EnvironmentBuilder.() -> Unit = {}): Environment =
    testEnvironment(timeSource = testCoroutineScheduler.timeSource, configure = configure)

internal fun fixedLimiter(
    environment: Environment,
    configure: ConcurrencyLimiterConfigBuilder.() -> Unit = {},
): ConcurrencyLimiter = concurrencyLimiter(LIMITER, environment) {
    algorithm = fixedLimit(LIMIT)
    configure()
}

internal fun TestScope.throttleOf(
    entropy: Entropy,
    configureEnvironment: EnvironmentBuilder.() -> Unit = {},
    configure: AdaptiveThrottleConfigBuilder.() -> Unit = {},
): AdaptiveThrottle {
    val environment = virtualEnvironment {
        this.entropy = entropy
        configureEnvironment()
    }
    return adaptiveThrottle(THROTTLE, environment, configure)
}

internal fun AdaptiveThrottle.refuse(times: Int) {
    repeat(times) {
        val permit = tryAcquire(Criticality.CriticalPlus)
        permit?.rejected()
    }
}

internal fun AdaptiveThrottle.admitted(): ThrottlePermit = checkNotNull(tryAcquire()) { "The throttle refused" }

internal suspend fun withScope(block: suspend (CoroutineScope) -> Unit) {
    val scope = CoroutineScope(currentCoroutineContext() + Job())
    try {
        block(scope)
    } finally {
        scope.cancel()
    }
}
