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

package com.davils.kredis.benchmark

import java.io.ByteArrayOutputStream
import kotlin.text.Charsets.US_ASCII

internal class Answers(valueSize: Int) {
    private val value: ByteArray = bulkOf(ByteArray(valueSize) { index -> ('a' + index % ALPHABET).code.toByte() })

    private val byName: Map<String, ByteArray> = mapOf(
        "HELLO" to HELLO,
        "CLIENT" to OK,
        "SELECT" to OK,
        "PING" to PONG,
        "SET" to OK,
        "GET" to value,
        "INCR" to INTEGER,
        "INCRBY" to INTEGER,
    )

    fun of(names: List<String>): ByteArray {
        val output = ByteArrayOutputStream()
        names.forEach { name -> output.write(byName[name] ?: UNKNOWN) }
        return output.toByteArray()
    }

    private companion object {
        private const val ALPHABET: Int = 26
        private const val TERMINATOR: String = "\r\n"

        private val OK: ByteArray = ascii("+OK$TERMINATOR")
        private val PONG: ByteArray = ascii("+PONG$TERMINATOR")
        private val INTEGER: ByteArray = ascii(":1$TERMINATOR")
        private val UNKNOWN: ByteArray = ascii("-ERR unknown command$TERMINATOR")

        private val HELLO: ByteArray = ascii(
            buildString {
                append("%7$TERMINATOR")
                append(bulk("server") + bulk("redis"))
                append(bulk("version") + bulk("8.2.0"))
                append(bulk("proto") + ":3$TERMINATOR")
                append(bulk("id") + ":1$TERMINATOR")
                append(bulk("mode") + bulk("standalone"))
                append(bulk("role") + bulk("master"))
                append(bulk("modules") + "*0$TERMINATOR")
            },
        )

        private fun bulk(text: String): String = "\$${text.length}$TERMINATOR$text$TERMINATOR"

        private fun bulkOf(bytes: ByteArray): ByteArray =
            ascii("\$${bytes.size}$TERMINATOR") + bytes + ascii(TERMINATOR)

        private fun ascii(text: String): ByteArray = text.toByteArray(US_ASCII)
    }
}
