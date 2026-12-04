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

package com.davils.kontinuity.adaptive.internal

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

internal class ThrottleCounts {
    private val throttled = AtomicLong(0L)
    private val verdicts: List<AtomicLong> = Verdict.entries.map { AtomicLong(0L) }

    val throttledCount: Long get() = throttled.load()

    fun throttled() {
        throttled.incrementAndFetch()
    }

    fun settled(verdict: Verdict) {
        verdicts[verdict.ordinal].incrementAndFetch()
    }

    fun of(verdict: Verdict): Long = verdicts[verdict.ordinal].load()
}
