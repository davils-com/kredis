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

package com.davils.kredis.core.fixture

import com.davils.kredis.core.reply.Reply
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class ScriptedServer(
    private val refused: (List<String>) -> Boolean = { false },
    private val responder: (List<String>) -> List<Reply>? = { null },
) {
    private val recorded = ConcurrentLinkedQueue<List<String>>()

    private val failingWrites = AtomicBoolean(false)

    val commands: List<List<String>> get() = recorded.toList()

    val names: List<String> get() = commands.map { command -> command.first() }

    var isWriteFailing: Boolean
        get() = failingWrites.load()
        set(value) {
            failingWrites.store(value)
        }

    fun isRefused(command: List<String>): Boolean = refused(command)

    fun answer(command: List<String>): List<Reply> {
        recorded += command
        return responder(command) ?: standard(command)
    }

    private fun standard(command: List<String>): List<Reply> {
        val name = command.first().uppercase()
        return listOf(standardReplies[name] ?: OK)
    }

    private companion object {
        private val standardReplies: Map<String, Reply> = mapOf("HELLO" to HELLO, "PING" to PONG)
    }
}
