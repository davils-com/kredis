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

package com.davils.kredis.core.internal.connection

import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.protocol.Word
import com.davils.kredis.core.reply.Reply
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch

@OptIn(ExperimentalAtomicApi::class)
internal class Expectation private constructor(val kind: String, private val words: List<ByteString>) {
    private val remaining = AtomicInt(words.size - 1)

    fun confirm(): Boolean = remaining.decrementAndFetch() <= 0

    fun refusalOf(reply: Reply): Reply.Push? {
        val error = reply as? Reply.Error ?: return null
        return Reply.Push(listOf(error) + words.map(Reply::Bulk))
    }

    companion object {
        private val kinds: Set<String> = setOf(
            "subscribe",
            "psubscribe",
            "ssubscribe",
            "unsubscribe",
            "punsubscribe",
            "sunsubscribe",
        )

        fun of(frame: Frame): Expectation? {
            val words = frame.words.mapNotNull { word -> (word as? Word.Plain)?.bytes }
            val name = words.firstOrNull()?.run { decodeToString().lowercase() }
            val kind = name?.takeIf { found -> found in kinds && words.size > 1 } ?: return null
            return Expectation(kind = kind, words = words)
        }
    }
}
