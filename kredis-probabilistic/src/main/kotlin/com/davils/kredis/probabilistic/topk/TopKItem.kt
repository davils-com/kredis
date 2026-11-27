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

import com.davils.kredis.core.command.Value

/**
 * An item of a top-k with its estimated count. Its `toString` never shows the item.
 *
 * @property item the item.
 * @property count the estimated count.
 * @since 1.0.0
 */
public class TopKItem(public val item: Value, public val count: Long) {
    private val parts: List<Any> get() = listOf(item, count)

    override fun equals(other: Any?): Boolean = other is TopKItem && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String = "TopKItem($item, count=$count)"
}
