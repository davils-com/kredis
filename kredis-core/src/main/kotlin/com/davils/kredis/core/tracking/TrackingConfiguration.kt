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

package com.davils.kredis.core.tracking

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.Limits
import com.davils.kredis.core.ViolationCodes
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.startsWith

/**
 * The client tracking of a client as [TrackingBuilder] describes it.
 *
 * @since 1.0.0
 */
public class TrackingConfiguration internal constructor(builder: TrackingBuilder) : Validatable {
    /**
     * Whether tracking is on.
     *
     * @since 1.0.0
     */
    public val isEnabled: Boolean = builder.isEnabled

    /**
     * How the server decides which keys the client hears about.
     *
     * @since 1.0.0
     */
    public val mode: TrackingMode = builder.mode

    /**
     * Whether the client does not hear about its own changes.
     *
     * @since 1.0.0
     */
    public val isNoLoop: Boolean = builder.isNoLoop

    /**
     * The prefixes of [TrackingMode.Broadcast].
     *
     * @since 1.0.0
     */
    public val prefixes: List<ByteString> = builder.prefixes.immutableList()

    override fun ValidationScope.validate() {
        if (prefixes.size > Limits.MAX_TRACKING_PREFIXES) {
            fail(::prefixes, "must hold at most ${Limits.MAX_TRACKING_PREFIXES} prefixes", ViolationCodes.INVALID_SIZE)
        }
        if (prefixes.isNotEmpty() && mode != TrackingMode.Broadcast) {
            fail(::prefixes, "are only used in the broadcast mode", ViolationCodes.INVALID_PREFIX)
        }
        if (prefixes.any { prefix -> prefix.size == 0 }) {
            fail(
                ::prefixes,
                "must not be empty",
                ViolationCodes.INVALID_PREFIX,
            )
        }
        if (!isOverlapping()) return
        fail(::prefixes, "must not overlap", ViolationCodes.INVALID_PREFIX)
    }

    private fun isOverlapping(): Boolean = prefixes.withIndex().any { (index, prefix) ->
        prefixes.withIndex().any { (other, candidate) -> other != index && candidate.startsWith(prefix) }
    }

    override fun toString(): String =
        "TrackingConfiguration(isEnabled=$isEnabled, mode=$mode, isNoLoop=$isNoLoop, prefixes=${prefixes.size})"
}
