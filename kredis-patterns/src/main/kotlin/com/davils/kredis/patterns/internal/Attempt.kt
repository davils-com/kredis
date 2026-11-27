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

package com.davils.kredis.patterns.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.lock.Lease
import com.davils.kredis.patterns.lock.LockFailure
import kotlin.time.Duration

internal sealed interface Attempt {
    val result: Outcome<Lease, LockFailure>

    val outcome: String

    class Won(val lease: Lease) : Attempt {
        override val result: Outcome<Lease, LockFailure> get() = Outcome.Success(lease)

        override val outcome: String get() = Outcomes.ACQUIRED
    }

    class Held(val ttl: Duration) : Attempt {
        override val result: Outcome<Lease, LockFailure> get() = Outcome.Failure(LockFailure.Busy)

        override val outcome: String get() = Outcomes.BUSY
    }

    class Broken(val failure: ClientFailure) : Attempt {
        override val result: Outcome<Lease, LockFailure> get() = Outcome.Failure(LockFailure.Failed(failure))

        override val outcome: String get() = Outcomes.FAILED
    }
}
