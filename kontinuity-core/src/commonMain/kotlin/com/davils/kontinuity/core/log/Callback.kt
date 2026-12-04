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

package com.davils.kontinuity.core.log

import com.davils.kore.core.annotation.DavilsInternal

/**
 * A callback of an instance whose failure kontinuity contains and goes on without, logged once per callback, kind
 * and instance name. Each filter of an instance is a callback of its own, so the failure of one never hides another.
 *
 * @since 1.3.0
 */
@DavilsInternal
public enum class Callback {
    /**
     * The entropy of the environment; secure randomness takes its place.
     *
     * @since 1.3.0
     */
    Entropy,

    /**
     * A predicate of the failure filter of an instance; the failure counts as recorded.
     *
     * @since 1.3.0
     */
    FailureFilter,

    /**
     * A predicate of the opening failure filter of a circuit breaker; the failure opens the breaker.
     *
     * @since 1.3.0
     */
    OpeningFailures,

    /**
     * A predicate of the filter of the failures that drain a rate limiter; the failure drains it.
     *
     * @since 1.3.0
     */
    DrainFailures,

    /**
     * The opening result filter of a circuit breaker; the result does not open the breaker.
     *
     * @since 1.3.0
     */
    OpeningResults,

    /**
     * The interval function of a retry; the backoff takes its place.
     *
     * @since 1.3.0
     */
    Interval,

    /**
     * The discard hook of a retry; the result is discarded without it.
     *
     * @since 1.3.0
     */
    DiscardHook,

    /**
     * The weigher of a cache; the write is refused.
     *
     * @since 1.3.0
     */
    Weigher,

    /**
     * The lifetime function of a cache; the entry expires at once.
     *
     * @since 1.3.0
     */
    Lifetime,

    /**
     * The supplier of the remaining time of a retry; the retry goes on as if no time were known.
     *
     * @since 1.4.0
     */
    Remaining,
}
