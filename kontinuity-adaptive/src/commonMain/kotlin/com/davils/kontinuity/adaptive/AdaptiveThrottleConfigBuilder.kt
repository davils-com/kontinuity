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
 * Builds an [AdaptiveThrottleConfig]; every property starts from the configuration the builder starts from.
 *
 * A builder is meant for one thread; it refuses every change once it was evaluated.
 *
 * @since 1.4.0
 */
@DavilsDsl
public class AdaptiveThrottleConfigBuilder internal constructor() : ValidatingBuilder<AdaptiveThrottleConfig>() {
    override val subject: String get() = "adaptive throttle configuration"

    /**
     * See [AdaptiveThrottleConfig.multiplier].
     *
     * @since 1.4.0
     */
    public var multiplier: Double = AdaptiveThrottleConfig.DEFAULT_MULTIPLIER
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [AdaptiveThrottleConfig.window].
     *
     * @since 1.4.0
     */
    public var window: Duration = AdaptiveThrottleConfig.DEFAULT_WINDOW
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [AdaptiveThrottleConfig.buckets].
     *
     * @since 1.4.0
     */
    public var buckets: Int = AdaptiveThrottleConfig.DEFAULT_BUCKETS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [AdaptiveThrottleConfig.rejections].
     *
     * @since 1.4.0
     */
    public var rejections: FailureFilter = AdaptiveThrottleConfig.DEFAULT_REJECTIONS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Sets [rejections] from a block: `rejections { record<OverloadedException>() }`.
     *
     * @param configure declares the rules.
     * @throws com.davils.kore.core.validation.report.ValidationException if the filter has too many rules.
     * @throws IllegalStateException if this builder was evaluated already.
     * @since 1.4.0
     */
    public fun rejections(configure: FailureFilterBuilder.() -> Unit) {
        rejections = failureFilter(configure)
    }

    internal fun from(base: AdaptiveThrottleConfig) {
        multiplier = base.multiplier
        window = base.window
        buckets = base.buckets
        rejections = base.rejections
    }

    override fun assemble(): AdaptiveThrottleConfig = AdaptiveThrottleConfig(this)
}
