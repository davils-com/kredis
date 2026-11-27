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

package com.davils.kredis.patterns.idempotency

import com.davils.kredis.core.command.Value

/**
 * What [IdempotencyStore.claim] found for a request.
 *
 * @since 1.0.0
 */
public sealed interface Claim {
    /**
     * The request is new and now belongs to the caller, until the lease of the store runs out.
     *
     * @property ticket the claim, to complete or abandon the request with.
     * @since 1.0.0
     */
    public class Claimed(public val ticket: Ticket) : Claim {
        override fun equals(other: Any?): Boolean = other is Claimed && other.ticket == ticket

        override fun hashCode(): Int = ticket.hashCode()

        override fun toString(): String = "Claimed"
    }

    /**
     * Another caller holds the request and has not completed it.
     *
     * @since 1.0.0
     */
    public object InProgress : Claim {
        override fun toString(): String = "InProgress"
    }

    /**
     * The request was completed before; its result is replayed.
     *
     * @property value the stored result, as the server keeps it.
     * @since 1.0.0
     */
    public class Completed(public val value: Value) : Claim {
        override fun equals(other: Any?): Boolean = other is Completed && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Completed($value)"
    }
}
