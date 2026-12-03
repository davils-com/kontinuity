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

package com.davils.kontinuity.core.log

import com.davils.kore.core.annotation.DavilsInternal
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * The count of one kind of record of an instance that may happen on every call; [InstanceLog.writeRepeated] writes
 * it only at the occurrences that are a power of two. A count is safe to use from any thread.
 *
 * @since 1.3.0
 */
@DavilsInternal
public class Repeats {
    private val count: AtomicLong = AtomicLong(0L)

    /**
     * Counts one more occurrence.
     *
     * @return the count of occurrences if it is a power of two, so the record is due, or `null`.
     * @since 1.3.0
     */
    public fun next(): Long? {
        val occurrences = count.incrementAndFetch()
        return occurrences.takeIf { it and it - 1L == 0L }
    }

    /**
     * Shows the count of occurrences.
     *
     * @return the count as text.
     * @since 1.3.0
     */
    override fun toString(): String = "Repeats(${count.load()})"
}
