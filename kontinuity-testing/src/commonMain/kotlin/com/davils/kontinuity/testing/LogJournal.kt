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

package com.davils.kontinuity.testing

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

internal class LogJournal(
    val failure: (() -> Throwable)?,
    val childFailure: (() -> Throwable)?,
    val onRecord: ((LoggedRecord) -> Unit)?,
) {
    private val recorded: MutableStateFlow<List<LoggedRecord>> = MutableStateFlow(emptyList())
    private val checked: AtomicLong = AtomicLong(0L)
    private val asked: AtomicLong = AtomicLong(0L)

    val records: List<LoggedRecord> get() = recorded.value

    val checks: Long get() = checked.load()

    val children: Long get() = asked.load()

    fun checked() {
        checked.incrementAndFetch()
    }

    fun asked() {
        asked.incrementAndFetch()
    }

    fun record(record: LoggedRecord) {
        recorded.update { records -> records + record }
    }
}
