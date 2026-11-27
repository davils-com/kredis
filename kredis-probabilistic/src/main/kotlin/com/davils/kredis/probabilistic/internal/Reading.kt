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

package com.davils.kredis.probabilistic.internal

import com.davils.kredis.core.reply.Reply

internal class Reading(reply: Reply) {
    private val fields: Map<String, Reply>? = Scalars.fieldsOf(reply)

    private var missing: Int = 0

    val isComplete: Boolean get() = fields != null && missing == 0

    fun long(name: String): Long {
        val value = optionalLong(name)
        if (value != null) return value
        missing++
        return 0
    }

    fun optionalLong(name: String): Long? = fields?.get(name)?.let(Scalars::longOf)

    fun double(name: String): Double {
        val value = fields?.get(name)?.let(Scalars::doubleOf)
        if (value != null) return value
        missing++
        return 0.0
    }
}
