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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kontinuity.timelimiter

import com.davils.kontinuity.core.environment
import com.davils.kore.core.failure.attempted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val THREADS: Int = 8
private const val CALLS_PER_THREAD: Int = 100
private const val MAX_DETACHED: Int = 4
private const val KINDS: Int = 4
private val CALL_TIMEOUT = 2.milliseconds
private val POLL = 5.milliseconds
private val TIMEOUT = 60.seconds

class TimeLimiterRaceTest : FunSpec({
    test("every call is counted exactly once and the detached calls never pass their limit") {
        val most = AtomicInt(0)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val limiter = timeLimiter("race", environment { scope(scope) }) {
            timeout = CALL_TIMEOUT
            strategy = TimeoutStrategy.Soft(isCancellingOnTimeout = false, maxDetached = MAX_DETACHED)
        }
        onThreads {
            repeat(CALLS_PER_THREAD) { index ->
                attempted {
                    limiter.execute {
                        val detached = limiter.snapshot().detachedInFlight
                        most.update { current -> current.coerceAtLeast(detached) }
                        check(index % KINDS != 0) { "planned failure" }
                        delay(CALL_TIMEOUT * (index % KINDS))
                    }
                }
            }
        }
        withContext(Dispatchers.Default) {
            withTimeout(TIMEOUT) { while (limiter.snapshot().detachedInFlight > 0) delay(POLL) }
        }
        scope.cancel()
        val snapshot = limiter.snapshot()
        val counted = snapshot.successful +
            snapshot.failed +
            snapshot.timedOut +
            snapshot.cancelled +
            snapshot.rejected
        counted shouldBe (THREADS * CALLS_PER_THREAD).toLong()
        (most.load() <= MAX_DETACHED) shouldBe true
    }
})

private suspend fun onThreads(work: suspend () -> Unit) = withContext(Dispatchers.Default) {
    val start = CompletableDeferred<Unit>()
    val workers = List(THREADS) {
        launch {
            start.await()
            work()
        }
    }
    start.complete(Unit)
    withTimeout(TIMEOUT) { workers.joinAll() }
}
