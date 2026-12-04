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
 * What an [AdaptiveThrottle] knows at one moment: the requests and accepts of its window, the probability of a local
 * rejection that follows from them, and its totals. Taking a snapshot changes nothing.
 *
 * Every request for a permit is counted exactly once as [throttled] or admitted, and every admitted call ends once,
 * as [accepted], [rejected] or [ignored].
 *
 * @property requests the requests of the window: local rejections, accepted and rejected calls.
 * @property accepts the calls of the window the service accepted.
 * @property probability `max(0, (requests - K × accepts) / (requests + 1))`, from 0 to below 1.
 * @property throttled how many calls the throttle rejected locally since it was created.
 * @property accepted how many permits ended as accepted.
 * @property rejected how many permits ended as rejected by the service.
 * @property ignored how many permits ended without being counted.
 * @since 1.4.0
 */
public class ThrottleSnapshot internal constructor(
    public val requests: Long,
    public val accepts: Long,
    public val probability: Double,
    public val throttled: Long,
    public val accepted: Long,
    public val rejected: Long,
    public val ignored: Long,
) {
    /**
     * Shows every value.
     *
     * @return the snapshot as text.
     * @since 1.4.0
     */
    override fun toString(): String = "ThrottleSnapshot(requests=$requests, accepts=$accepts, " +
        "probability=$probability, throttled=$throttled, accepted=$accepted, rejected=$rejected, ignored=$ignored)"
}
