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

import com.davils.kontinuity.core.filter.FailureFilter
import com.davils.kontinuity.core.filter.FailureFilterBuilder
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import com.davils.kontinuity.core.filter.failures as failureFilter

/**
 * Builds a [ConcurrencyLimiterConfig]; every property starts from the configuration the builder starts from.
 *
 * A builder is meant for one thread; it refuses every change once it was evaluated.
 *
 * @since 1.4.0
 */
@DavilsDsl
public class ConcurrencyLimiterConfigBuilder internal constructor() : ValidatingBuilder<ConcurrencyLimiterConfig>() {
    override val subject: String get() = "concurrency limiter configuration"

    /**
     * See [ConcurrencyLimiterConfig.algorithm]; set it with [fixedLimit], [aimdLimit], [vegasLimit] or
     * [gradient2Limit].
     *
     * @since 1.4.0
     */
    public var algorithm: LimitAlgorithm = DEFAULT_ALGORITHM
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [ConcurrencyLimiterConfig.shares].
     *
     * @since 1.4.0
     */
    public var shares: CriticalityShares = CriticalityShares.Default
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [ConcurrencyLimiterConfig.window].
     *
     * @since 1.4.0
     */
    public var window: Duration = ConcurrencyLimiterConfig.DEFAULT_WINDOW
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [ConcurrencyLimiterConfig.minWindowSamples].
     *
     * @since 1.4.0
     */
    public var minWindowSamples: Int = ConcurrencyLimiterConfig.DEFAULT_WINDOW_SAMPLES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [ConcurrencyLimiterConfig.drops].
     *
     * @since 1.4.0
     */
    public var drops: FailureFilter = ConcurrencyLimiterConfig.DEFAULT_DROPS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Sets [shares] from a block that starts from the current shares: `shares { sheddable = 0.5 }`.
     *
     * The block may appear once; a second block is reported as a duplicate when the configuration is built.
     *
     * @param configure changes the shares.
     * @throws IllegalStateException if this builder was evaluated already.
     * @since 1.4.0
     */
    public fun shares(configure: CriticalitySharesBuilder.() -> Unit) {
        val builder = CriticalitySharesBuilder()
        builder.from(shares)
        val built = nested(builder, ConcurrencyLimiterConfig::shares, configure) ?: return
        shares = built
    }

    /**
     * Sets [drops] from a block: `drops { record<TimeoutException>() }`.
     *
     * @param configure declares the rules.
     * @throws com.davils.kore.core.validation.report.ValidationException if the filter has too many rules.
     * @throws IllegalStateException if this builder was evaluated already.
     * @since 1.4.0
     */
    public fun drops(configure: FailureFilterBuilder.() -> Unit) {
        drops = failureFilter(configure)
    }

    internal fun from(base: ConcurrencyLimiterConfig) {
        algorithm = base.algorithm
        shares = base.shares
        window = base.window
        minWindowSamples = base.minWindowSamples
        drops = base.drops
    }

    override fun assemble(): ConcurrencyLimiterConfig = ConcurrencyLimiterConfig(this)

    private companion object {
        val DEFAULT_ALGORITHM: LimitAlgorithm = gradient2Limit()
    }
}
