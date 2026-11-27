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

package com.davils.kredis.commands.stream

import com.davils.kredis.commands.internal.milliseconds
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import kotlin.time.Duration

private const val APPROXIMATE: String = "~"
private const val EXACT: String = "="

internal fun CommandBuilder.id(id: StreamId) {
    token(id.text)
}

internal fun CommandBuilder.ids(ids: List<StreamId>) {
    ids.forEach { entry -> id(entry) }
}

internal fun CommandBuilder.trimmed(trim: StreamTrim) {
    when (trim) {
        is StreamTrim.MaxLength -> {
            token("MAXLEN")
            approximated(trim.isApproximate)
            number(trim.length)
        }

        is StreamTrim.MinId -> {
            token("MINID")
            approximated(trim.isApproximate)
            id(trim.id)
        }
    }
}

internal fun CommandBuilder.blocking(timeout: Duration) {
    token("BLOCK")
    milliseconds(timeout)
}

internal fun CommandBuilder.streams(streams: Map<Key, StreamId>) {
    token("STREAMS")
    keys(streams.keys)
    streams.values.forEach { position -> id(position) }
}

private fun CommandBuilder.approximated(isApproximate: Boolean) {
    token(APPROXIMATE.takeIf { isApproximate } ?: EXACT)
}
