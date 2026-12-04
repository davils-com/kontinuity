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

@file:OptIn(DavilsInternal::class)

package com.davils.kontinuity.retry.internal

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.core.backoff.Backoff
import com.davils.kontinuity.core.backoff.delayBefore
import com.davils.kontinuity.core.filter.FailureVerdict
import com.davils.kontinuity.core.log.Callback
import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kontinuity.retry.RetriesExhaustedException
import com.davils.kontinuity.retry.RetryConfig
import com.davils.kontinuity.retry.RetryInterval
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import kotlin.time.Duration

private const val RESULT: String = "result"
private const val UNNAMED_FAILURE: String = "Throwable"
private const val UNNAMED_RESULT: String = "Any"
private const val NULL_RESULT: String = "null"

internal class RetryRun(
    private val config: RetryConfig,
    private val entropy: Entropy,
    private val reporter: Reporter,
    private val log: InstanceLog,
) {
    private var attempt: Int = 1
    private var previous: Duration = Duration.ZERO
    private var isConcluded: Boolean = false
    private var pending: PlannedRetry? = null

    init {
        config.budget?.deposit()
    }

    fun decide(outcome: Result<Any?>): Decision = outcome.fold(onSuccess = ::judged, onFailure = ::failed)

    fun decideWithoutDeadline(outcome: Result<Any?>): Decision {
        val decision = decide(outcome)
        if (decision !is Decision.Again) return decision
        return proceed(remaining = null)
    }

    fun proceed(remaining: Duration?): Decision {
        val plan = checkNotNull(pending) { "The retry planned no attempt" }
        pending = null
        val permission = permissionFor(plan, remaining)
        if (permission == Permission.Granted) return committed(plan)
        return stopped(plan, permission)
    }

    fun settleOpen(isCancelled: Boolean) {
        if (isConcluded) return
        isConcluded = true
        reporter.abandoned(attempts = attempt, isCancelled = isCancelled)
    }

    private fun failed(failure: Throwable): Decision {
        val type = failure::class.simpleName ?: UNNAMED_FAILURE
        val verdict = config.failures.verdictOf(failure, log)
        if (verdict == FailureVerdict.Recorded) return retriedOrFailed(failure, type)
        conclude()
        reporter.ignored(attempt, type)
        return Decision.Fail(failure)
    }

    private fun retriedOrFailed(failure: Throwable, type: String): Decision {
        if (attempt < config.maxAttempts) return planned(failure = failure, result = null, reasonType = type)
        conclude()
        reporter.exhausted(attempt, type)
        return Decision.Fail(failure)
    }

    private fun judged(result: Any?): Decision {
        val judgement = isolated { config.results.isFailure(result) }
        val problem = judgement.exceptionOrNull() ?: return verdictOn(result, judgement.getOrThrow())
        discard(result)
        conclude()
        reporter.ignored(attempt, problem::class.simpleName ?: UNNAMED_FAILURE)
        return Decision.Fail(problem)
    }

    private fun verdictOn(result: Any?, isFailure: Boolean): Decision {
        if (isFailure) return retriedOrReturned(result)
        conclude()
        reporter.succeeded(attempt)
        return Decision.Return
    }

    private fun retriedOrReturned(result: Any?): Decision {
        if (attempt < config.maxAttempts) return planned(failure = null, result = result, reasonType = RESULT)
        conclude()
        reporter.exhausted(attempt, RESULT)
        return givenUp(result, Permission.Exhausted)
    }

    private fun givenUp(result: Any?, permission: Permission): Decision {
        val isThrown = permission == Permission.Exhausted && config.isFailingAfterMaxAttempts
        if (!isThrown) return Decision.Return
        discard(result)
        val exhaustion = RetriesExhaustedException(
            instance = reporter.name,
            attempts = attempt,
            resultType = typeOf(result),
        )
        return Decision.Fail(exhaustion)
    }

    private fun planned(failure: Throwable?, result: Any?, reasonType: String): Decision {
        val delay = delayBefore(attempt + 1, failure, result)
        pending = PlannedRetry(failure = failure, result = result, reasonType = reasonType, delay = delay)
        return Decision.Again(delay)
    }

    private fun permissionFor(plan: PlannedRetry, remaining: Duration?): Permission {
        val isOutlived = remaining != null && plan.delay >= remaining
        if (isOutlived) {
            reporter.outlived(attempt = attempt + 1, delay = plan.delay)
            return Permission.Abandoned
        }
        val isGranted = config.budget?.tryWithdraw() != false
        if (!isGranted) reporter.budgetDenied(attempt + 1)
        return Permission.Granted.takeIf { isGranted } ?: Permission.Denied
    }

    private fun committed(plan: PlannedRetry): Decision {
        val next = attempt + 1
        reporter.retrying(attempt = next, delay = plan.delay, reasonType = plan.reasonType)
        if (plan.failure == null) discard(plan.result)
        attempt = next
        previous = plan.delay
        return Decision.Again(plan.delay)
    }

    private fun stopped(plan: PlannedRetry, permission: Permission): Decision {
        conclude()
        reporter.exhausted(attempt, plan.reasonType)
        val failure = plan.failure ?: return givenUp(plan.result, permission)
        return Decision.Fail(failure)
    }

    private fun delayBefore(next: Int, failure: Throwable?, result: Any?): Duration {
        val chosen = config.interval?.let { interval ->
            chosenDelay(
                interval = interval,
                next = next,
                failure = failure,
                result = result,
            )
        }
        val delay = chosen ?: config.backoff.delayBefore(
            attempt = next,
            previous = previous,
            entropy = entropy,
            log = log,
        )
        log.flush()
        return delay.coerceIn(minimumValue = Duration.ZERO, maximumValue = Backoff.HARD_MAXIMUM_DELAY)
    }

    private fun chosenDelay(interval: RetryInterval, next: Int, failure: Throwable?, result: Any?): Duration? {
        val chosen = isolated { interval.delayBefore(next, failure, result) }
        chosen.exceptionOrNull()?.let { problem -> log.contained(Callback.Interval, problem) }
        return chosen.getOrNull()
    }

    private fun discard(result: Any?) {
        val hook = config.onDiscardedResult ?: return
        val discarded = isolated { hook(result) }
        discarded.exceptionOrNull()?.let { problem -> log.contained(Callback.DiscardHook, problem) }
    }

    private fun conclude() {
        isConcluded = true
    }

    private fun typeOf(result: Any?): String {
        if (result == null) return NULL_RESULT
        return result::class.simpleName ?: UNNAMED_RESULT
    }
}
