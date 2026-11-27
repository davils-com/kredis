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
import java.util.concurrent.ConcurrentHashMap

internal class Store {
    private val values = ConcurrentHashMap<String, String>()

    private val handlers: Map<String, (List<String>) -> Reply> = mapOf(
        "GET" to ::got,
        "SET" to ::stored,
        "INCR" to ::incremented,
        "DEL" to ::deleted,
    )

    fun answer(command: List<String>): List<Reply>? {
        val handler = handlers[command.first().uppercase()] ?: return null
        return listOf(handler(command))
    }

    private fun got(command: List<String>): Reply = values[command[1]]?.let(::bulk) ?: Reply.Nil

    private fun stored(command: List<String>): Reply {
        values[command[1]] = command[2]
        return OK
    }

    private fun incremented(command: List<String>): Reply {
        val next = (values[command[1]]?.toLong() ?: 0L) + 1
        values[command[1]] = next.toString()
        return integer(next)
    }

    private fun deleted(command: List<String>): Reply {
        val removed = values.remove(command[1])
        return integer(listOfNotNull(removed).size.toLong())
    }
}
