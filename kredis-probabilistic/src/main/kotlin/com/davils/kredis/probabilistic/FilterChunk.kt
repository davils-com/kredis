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

package com.davils.kredis.probabilistic

import kotlinx.io.bytestring.ByteString

/**
 * A chunk of the dump of a Bloom or cuckoo filter, as `BF.SCANDUMP` and `CF.SCANDUMP` return it and `BF.LOADCHUNK`
 * and `CF.LOADCHUNK` take it back. Its `toString` shows only the size of the data.
 *
 * @property iterator the iterator that reads the next chunk; 0 after the last chunk.
 * @property data the bytes of the chunk, empty after the last chunk.
 * @since 1.0.0
 */
public class FilterChunk(public val iterator: Long, public val data: ByteString) {
    /**
     * Whether the dump ends with this chunk.
     *
     * @since 1.0.0
     */
    public val isLast: Boolean get() = iterator == 0L

    override fun equals(other: Any?): Boolean = other is FilterChunk && other.iterator == iterator && other.data == data

    override fun hashCode(): Int = iterator.hashCode() * HASH_FACTOR + data.hashCode()

    override fun toString(): String = "FilterChunk(iterator=$iterator, ${data.size} bytes)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
