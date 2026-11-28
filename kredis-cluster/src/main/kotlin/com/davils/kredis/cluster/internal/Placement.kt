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

package com.davils.kredis.cluster.internal

import com.davils.kredis.cluster.Slots
import com.davils.kredis.core.command.Command

internal sealed interface Placement {
    object Anywhere : Placement

    data class At(val slot: Int) : Placement

    object Spread : Placement

    companion object {
        private const val SCAN: String = "SCAN"

        fun of(command: Command<*>): Placement {
            val slots = command.keys.map(Slots::of).toSet()
            val isNodeWalk = slots.isEmpty() && command.name.equals(SCAN, ignoreCase = true)
            if (slots.isEmpty() && !isNodeWalk) return Anywhere
            return slots.singleOrNull()?.let(::At) ?: Spread
        }
    }
}
