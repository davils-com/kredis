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

package com.davils.kredis.probabilistic.topk

/**
 * What `TOPK.INFO` tells about a top-k.
 *
 * @property k the number of items the top-k keeps.
 * @property width the number of counters in a row.
 * @property depth the number of rows.
 * @property decay the probability that a counter of another item decays.
 * @since 1.0.0
 */
public class TopKInfo(public val k: Long, public val width: Long, public val depth: Long, public val decay: Double) {
    private val parts: List<Any> get() = listOf(k, width, depth, decay)

    override fun equals(other: Any?): Boolean = other is TopKInfo && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String = "TopKInfo(k=$k, width=$width, depth=$depth, decay=$decay)"
}
