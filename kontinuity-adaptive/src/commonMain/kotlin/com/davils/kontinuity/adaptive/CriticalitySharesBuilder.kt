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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Builds [CriticalityShares]; every share starts from the shares the builder starts from.
 *
 * A builder is meant for one thread; it refuses every change once it was evaluated.
 *
 * @since 1.4.0
 */
@DavilsDsl
public class CriticalitySharesBuilder internal constructor() : ValidatingBuilder<CriticalityShares>() {
    override val subject: String get() = "criticality shares"

    /**
     * See [CriticalityShares.criticalPlus].
     *
     * @since 1.4.0
     */
    public var criticalPlus: Double = CriticalityShares.DEFAULT_CRITICAL_PLUS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [CriticalityShares.critical].
     *
     * @since 1.4.0
     */
    public var critical: Double = CriticalityShares.DEFAULT_CRITICAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [CriticalityShares.sheddablePlus].
     *
     * @since 1.4.0
     */
    public var sheddablePlus: Double = CriticalityShares.DEFAULT_SHEDDABLE_PLUS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * See [CriticalityShares.sheddable].
     *
     * @since 1.4.0
     */
    public var sheddable: Double = CriticalityShares.DEFAULT_SHEDDABLE
        set(value) {
            checkOpen()
            field = value
        }

    internal fun from(base: CriticalityShares) {
        criticalPlus = base.criticalPlus
        critical = base.critical
        sheddablePlus = base.sheddablePlus
        sheddable = base.sheddable
    }

    override fun assemble(): CriticalityShares = CriticalityShares(this)
}
