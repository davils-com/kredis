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

package com.davils.kredis.core.internal.protocol

import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.io.readString

private val CRLF: String = charArrayOf('\r', '\n').concatToString()

class RespWriterTest : FunSpec({
    context("a frame") {
        test("is an array of bulk strings, so no argument can end the command") {
            val frame = Frame.ofBytes(listOf("SET".encodeToByteString(), "a${CRLF}DEL b".encodeToByteString()))
            val written = RespWriter.writeAll(listOf(frame))
            written.readString() shouldBe "*2$CRLF$3${CRLF}SET$CRLF$8${CRLF}a${CRLF}DEL b$CRLF"
        }

        test("writes a secret as its bytes in UTF-8") {
            val frame = Frame(listOf(Word.Plain("AUTH".encodeToByteString()), Word.Secret(SecretText.of("pä"))))
            RespWriter.writeAll(listOf(frame)).readString() shouldBe "*2$CRLF$4${CRLF}AUTH$CRLF$3${CRLF}pä$CRLF"
        }

        test("writes many frames in order") {
            val text = RespWriter.writeAll(listOf(Frame.of("PING"), Frame.of("ECHO", "x"))).readString()
            text shouldBe "*1$CRLF$4${CRLF}PING$CRLF*2$CRLF$4${CRLF}ECHO$CRLF$1${CRLF}x$CRLF"
        }
    }
})
