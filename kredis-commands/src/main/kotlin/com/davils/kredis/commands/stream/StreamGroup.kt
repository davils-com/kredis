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

/**
 * A consumer group of a stream, as `XINFO GROUPS` describes it.
 *
 * @property name the name of the group.
 * @property consumers how many consumers the group has.
 * @property pending how many entries were delivered and not acknowledged.
 * @property lastDelivered the id of the last entry delivered to the group.
 * @since 1.0.0
 */
public class StreamGroup(
    public val name: String,
    public val consumers: Long,
    public val pending: Long,
    public val lastDelivered: StreamId,
) {
    override fun equals(other: Any?): Boolean = other is StreamGroup &&
        other.name == name &&
        other.consumers == consumers &&
        other.pending == pending &&
        other.lastDelivered == lastDelivered

    override fun hashCode(): Int = listOf(name, consumers, pending, lastDelivered).hashCode()

    override fun toString(): String =
        "StreamGroup(consumers=$consumers, pending=$pending, lastDelivered=$lastDelivered)"
}
