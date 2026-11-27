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

package com.davils.kredis.search.aggregate

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * A reducer of a group of an aggregation, such as a count or a sum. Reducers are made by the functions of this
 * package, such as [count] or [sum]; their fields are named without the leading `@`, which is added when the command
 * is built.
 *
 * @property function the name of the function, such as `COUNT`.
 * @property field the field the reducer reads, or `null` for [count].
 * @param extra the arguments that follow the field, such as the fraction of [quantile].
 * @property alias the name of the result, or `null` for the default of the server.
 * @since 1.0.0
 */
public class Reducer internal constructor(
    public val function: String,
    public val field: String?,
    extra: List<Double>,
    public val alias: String?,
) {
    /**
     * The arguments that follow the field.
     *
     * @since 1.0.0
     */
    public val extra: List<Double> = extra.immutableList()

    private val identity: List<Any?> get() = listOf(function, this.field, extra, alias)

    override fun equals(other: Any?): Boolean = other is Reducer && other.identity == identity

    override fun hashCode(): Int = identity.hashCode()

    override fun toString(): String = "Reducer($function)"
}
