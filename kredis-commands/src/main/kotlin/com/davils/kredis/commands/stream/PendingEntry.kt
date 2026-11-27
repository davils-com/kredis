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

package com.davils.kredis.commands.stream

import kotlin.time.Duration

/**
 * An entry that was delivered to a consumer and not acknowledged, as `XPENDING` lists it.
 *
 * @property id the id of the entry.
 * @property consumer the consumer that holds it.
 * @property idle how long ago it was delivered last.
 * @property deliveries how often it was delivered.
 * @since 1.0.0
 */
public class PendingEntry(
    public val id: StreamId,
    public val consumer: String,
    public val idle: Duration,
    public val deliveries: Long,
) {
    override fun equals(other: Any?): Boolean = other is PendingEntry &&
        other.id == id &&
        other.consumer == consumer &&
        other.idle == idle &&
        other.deliveries == deliveries

    override fun hashCode(): Int = listOf(id, consumer, idle, deliveries).hashCode()

    override fun toString(): String = "PendingEntry($id, idle=$idle, deliveries=$deliveries)"
}
