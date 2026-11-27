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
import com.davils.kore.core.collection.immutableList
import com.davils.kredis.core.command.Key

/**
 * The entries `XREAD` or `XREADGROUP` read from one stream. Its `toString` shows neither the key nor the fields.
 *
 * @property key the key of the stream.
 * @param entries the entries, in the order of their ids.
 * @since 1.0.0
 */
public class StreamMessages(public val key: Key, entries: List<StreamEntry>) {
    /**
     * The entries, in the order of their ids.
     *
     * @since 1.0.0
     */
    public val entries: List<StreamEntry> = entries.immutableList()

    override fun equals(other: Any?): Boolean = other is StreamMessages && other.key == key && other.entries == entries

    override fun hashCode(): Int = key.hashCode() * HASH_FACTOR + entries.hashCode()

    override fun toString(): String = "StreamMessages($key, ${entries.size} entries)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
