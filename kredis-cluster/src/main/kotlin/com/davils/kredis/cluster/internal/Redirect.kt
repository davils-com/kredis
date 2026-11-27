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

package com.davils.kredis.cluster.internal

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.cluster.Slots
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode

internal data class Redirect(val slot: Int, val target: ServerAddress, val isAsk: Boolean, val failure: ClientFailure) {
    override fun toString(): String = "Redirect(slot=$slot, target=$target, isAsk=$isAsk)"

    companion object {
        private const val SEPARATOR: Char = ' '
        private const val PORT_SEPARATOR: Char = ':'
        private const val PARTS: Int = 3
        private val codes: Set<ErrorCode> = setOf(ErrorCode.Moved, ErrorCode.Ask)

        fun isRedirect(failure: ClientFailure): Boolean = (failure as? ClientFailure.Server)?.code in codes

        fun of(failure: ClientFailure, asked: ServerAddress): Redirect? {
            val server = (failure as? ClientFailure.Server)?.takeIf { found -> found.code in codes } ?: return null
            return parsed(server, asked)
        }

        private fun parsed(server: ClientFailure.Server, asked: ServerAddress): Redirect? {
            val detail = server.detail
            val parts = detail.split(SEPARATOR)
            val slot = slotOf(parts.getOrNull(1)).takeIf { parts.size == PARTS }
            val target = parts.getOrNull(2).orEmpty()
            val port = portOf(target.substringAfterLast(PORT_SEPARATOR, missingDelimiterValue = ""))
            val host = hostOf(target.substringBeforeLast(PORT_SEPARATOR, missingDelimiterValue = ""), asked)
            if (slot == null || port == null || host == null) return null
            return Redirect(
                slot = slot,
                target = ServerAddress(host, port),
                isAsk = server.code == ErrorCode.Ask,
                failure = server,
            )
        }

        private fun slotOf(text: String?): Int? {
            val number = text?.toIntOrNull()
            return number?.takeIf { found -> found in 0 until Slots.COUNT }
        }

        private fun portOf(text: String): Port? {
            val number = text.toIntOrNull()
            return number?.takeIf { found -> found in 1..Port.MAX.value }?.let(::Port)
        }

        private fun hostOf(text: String, asked: ServerAddress): Host? {
            if (text.isEmpty()) return asked.host
            return Host.parseOrNull(text)
        }
    }
}
