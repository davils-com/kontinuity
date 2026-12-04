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

/**
 * What a [ConcurrencyLimiter] knows at one moment: its limit, its calls in flight and its totals. Taking a snapshot
 * changes nothing.
 *
 * Every request for a permit is counted exactly once, as [admitted] or [rejected], and every admitted call ends once,
 * as [succeeded], [dropped] or [ignored], so `admitted - succeeded - dropped - ignored` is the number of calls in
 * flight once the limiter is quiet. Each value is read on its own, so a snapshot taken while calls run may show a
 * call as admitted but not yet in flight.
 *
 * @property limit the limit at this moment.
 * @property inFlight the calls that hold a permit.
 * @property admitted how many calls received a permit since the limiter was created.
 * @property rejected how many calls the limiter refused.
 * @property succeeded how many permits ended with a latency.
 * @property dropped how many permits ended with a drop.
 * @property ignored how many permits ended without a sample.
 * @since 1.4.0
 */
public class ConcurrencyLimiterSnapshot internal constructor(
    public val limit: Int,
    public val inFlight: Int,
    public val admitted: Long,
    public val rejected: Long,
    public val succeeded: Long,
    public val dropped: Long,
    public val ignored: Long,
) {
    /**
     * Shows every value.
     *
     * @return the snapshot as text.
     * @since 1.4.0
     */
    override fun toString(): String = "ConcurrencyLimiterSnapshot(limit=$limit, inFlight=$inFlight, " +
        "admitted=$admitted, rejected=$rejected, succeeded=$succeeded, dropped=$dropped, ignored=$ignored)"
}
