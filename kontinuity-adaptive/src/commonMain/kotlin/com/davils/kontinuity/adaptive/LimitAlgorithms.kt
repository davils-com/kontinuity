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

package com.davils.kontinuity.adaptive

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_INITIAL: Int = 20
private const val DEFAULT_MIN: Int = 1
private const val DEFAULT_MAX: Int = 1_000
private const val DEFAULT_BACKOFF: Double = 0.9
private const val DEFAULT_VEGAS_SMOOTHING: Double = 1.0
private const val DEFAULT_PROBE_MULTIPLIER: Int = 30
private const val DEFAULT_TOLERANCE: Double = 1.5
private const val DEFAULT_GRADIENT_SMOOTHING: Double = 0.2
private const val DEFAULT_LONG_WINDOW: Int = 600
private val DEFAULT_TIMEOUT: Duration = 5.seconds

/**
 * Returns a limit that never changes.
 *
 * @param limit the limit, from 1 to [LimitAlgorithm.HARD_LIMIT].
 * @return the algorithm.
 * @throws com.davils.kore.core.validation.report.ValidationException if [limit] is out of its bounds.
 * @since 1.4.0
 */
public fun fixedLimit(limit: Int): LimitAlgorithm.Fixed = LimitAlgorithm.Fixed(limit)

/**
 * Returns an additive-increase, multiplicative-decrease limit; see [LimitAlgorithm.Aimd].
 *
 * @param initial the first limit, from [min] to [max]; 20 by default.
 * @param min the lowest limit, at least 1; 1 by default.
 * @param max the highest limit, at most [LimitAlgorithm.HARD_LIMIT]; 1,000 by default.
 * @param backoff the factor of a decrease, from [LimitAlgorithm.MIN_BACKOFF] to [LimitAlgorithm.MAX_BACKOFF]; 0.9 by
 *   default.
 * @param timeout the average latency above which a window counts as overloaded; five seconds by default, positive and
 *   at most [LimitAlgorithm.HARD_TIMEOUT].
 * @return the algorithm.
 * @throws com.davils.kore.core.validation.report.ValidationException if a value is out of its bounds; the report names
 *   every problem.
 * @since 1.4.0
 */
public fun aimdLimit(
    initial: Int = DEFAULT_INITIAL,
    min: Int = DEFAULT_MIN,
    max: Int = DEFAULT_MAX,
    backoff: Double = DEFAULT_BACKOFF,
    timeout: Duration = DEFAULT_TIMEOUT,
): LimitAlgorithm.Aimd = LimitAlgorithm.Aimd(
    initial = initial,
    min = min,
    max = max,
    backoff = backoff,
    timeout = timeout,
)

/**
 * Returns a TCP Vegas limit; see [LimitAlgorithm.Vegas].
 *
 * @param initial the first limit, from [min] to [max]; 20 by default.
 * @param min the lowest limit, at least 1; 1 by default.
 * @param max the highest limit, at most [LimitAlgorithm.HARD_LIMIT]; 1,000 by default.
 * @param smoothing how much of a new estimate is taken per window, from [LimitAlgorithm.MIN_SMOOTHING] to 1; 1 by
 *   default.
 * @param probeMultiplier how many windows per unit of the limit pass between two probes of the lowest latency, from 1
 *   to [LimitAlgorithm.HARD_PROBE_MULTIPLIER]; 30 by default.
 * @return the algorithm.
 * @throws com.davils.kore.core.validation.report.ValidationException if a value is out of its bounds; the report names
 *   every problem.
 * @since 1.4.0
 */
public fun vegasLimit(
    initial: Int = DEFAULT_INITIAL,
    min: Int = DEFAULT_MIN,
    max: Int = DEFAULT_MAX,
    smoothing: Double = DEFAULT_VEGAS_SMOOTHING,
    probeMultiplier: Int = DEFAULT_PROBE_MULTIPLIER,
): LimitAlgorithm.Vegas = LimitAlgorithm.Vegas(
    initial = initial,
    min = min,
    max = max,
    smoothing = smoothing,
    probeMultiplier = probeMultiplier,
)

/**
 * Returns a Gradient2 limit, the default algorithm of a [ConcurrencyLimiter]; see [LimitAlgorithm.Gradient2].
 *
 * @param initial the first limit, from [min] to [max]; 20 by default.
 * @param min the lowest limit, at least 1; 1 by default.
 * @param max the highest limit, at most [LimitAlgorithm.HARD_LIMIT]; 1,000 by default.
 * @param tolerance how much slower than the long-term average a window may be before the limit shrinks, from 1 to
 *   [LimitAlgorithm.HARD_TOLERANCE]; 1.5 by default.
 * @param smoothing how much of a new estimate is taken per window, from [LimitAlgorithm.MIN_SMOOTHING] to 1; 0.2 by
 *   default.
 * @param longWindow how many windows the long-term average spans, from [LimitAlgorithm.MIN_LONG_WINDOW] to
 *   [LimitAlgorithm.HARD_LONG_WINDOW]; 600 by default.
 * @param queue how many calls above the limit the estimate allows to queue; [Headroom.SquareRoot] by default.
 * @return the algorithm.
 * @throws com.davils.kore.core.validation.report.ValidationException if a value is out of its bounds; the report names
 *   every problem.
 * @since 1.4.0
 */
public fun gradient2Limit(
    initial: Int = DEFAULT_INITIAL,
    min: Int = DEFAULT_MIN,
    max: Int = DEFAULT_MAX,
    tolerance: Double = DEFAULT_TOLERANCE,
    smoothing: Double = DEFAULT_GRADIENT_SMOOTHING,
    longWindow: Int = DEFAULT_LONG_WINDOW,
    queue: Headroom = Headroom.SquareRoot,
): LimitAlgorithm.Gradient2 = LimitAlgorithm.Gradient2(
    initial = initial,
    min = min,
    max = max,
    tolerance = tolerance,
    smoothing = smoothing,
    longWindow = longWindow,
    queue = queue,
)

/**
 * Returns a headroom of the same [calls] at every limit; see [Headroom.Constant].
 *
 * @param calls the calls above the limit, from 0 to [LimitAlgorithm.HARD_LIMIT].
 * @return the headroom.
 * @throws com.davils.kore.core.validation.report.ValidationException if [calls] is out of its bounds.
 * @since 1.4.0
 */
public fun constantHeadroom(calls: Int): Headroom.Constant = Headroom.Constant(calls)
