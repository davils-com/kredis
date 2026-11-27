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

package com.davils.kredis.patterns.queue

import com.davils.kredis.commands.stream.StreamId

/**
 * An entry of a [Queue] handed to a consumer. It stays pending until it is acknowledged or rejected; an entry left
 * pending past the visibility timeout is delivered again. Its `toString` shows the id and the attempt, never the
 * value.
 *
 * @param V the type of the value.
 * @property id the id of the entry in the stream.
 * @property value the decoded payload.
 * @property attempt the delivery of the entry this is, from 1.
 * @since 1.0.0
 */
public class Delivery<out V>(public val id: StreamId, public val value: V, public val attempt: Long) {
    override fun equals(other: Any?): Boolean =
        other is Delivery<*> && other.id == id && other.value == value && other.attempt == attempt

    override fun hashCode(): Int = listOf(id, value, attempt).hashCode()

    override fun toString(): String = "Delivery($id, attempt=$attempt)"
}
