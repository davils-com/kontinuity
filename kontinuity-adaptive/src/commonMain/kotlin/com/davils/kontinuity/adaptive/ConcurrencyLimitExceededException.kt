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

import com.davils.kontinuity.core.CallRejectedException
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kore.core.concurrency.Criticality

/**
 * A [ConcurrencyLimiter] refused a call because the calls in flight reached the share of the limit of its
 * criticality; the call never ran.
 *
 * The message names only the name of the limiter and the token of the criticality, never the limit or anything of
 * the call.
 *
 * @param instance the name of the limiter.
 * @property criticality the criticality of the refused call.
 * @since 1.4.0
 */
public class ConcurrencyLimitExceededException internal constructor(
    instance: InstanceName,
    public val criticality: Criticality,
) : CallRejectedException(
    instance = instance,
    kind = ResilienceKind.ConcurrencyLimiter,
    message = "The concurrency limiter $instance is at its limit for ${criticality.token} calls",
)
