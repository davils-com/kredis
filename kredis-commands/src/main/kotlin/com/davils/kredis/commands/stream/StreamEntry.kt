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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.commands.stream

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap
import com.davils.kredis.core.command.Value

/**
 * An entry of a stream. Its `toString` shows the id, never the fields.
 *
 * @property id the id.
 * @param fields the fields and their values; a field named twice keeps its last value, and an entry that was
 *   deleted while it was pending has none.
 * @since 1.0.0
 */
public class StreamEntry(public val id: StreamId, fields: Map<Value, Value>) {
    /**
     * The fields and their values.
     *
     * @since 1.0.0
     */
    public val fields: Map<Value, Value> = fields.immutableMap()

    override fun equals(other: Any?): Boolean = other is StreamEntry && other.id == id && other.fields == fields

    override fun hashCode(): Int = id.hashCode() * HASH_FACTOR + fields.hashCode()

    override fun toString(): String = "StreamEntry($id, ${fields.size} fields)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
