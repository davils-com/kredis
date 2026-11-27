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

import com.davils.kredis.core.reply.Reply
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.encodeToByteString

private const val TEXT: String = "text"

class FieldsTest : FunSpec({
    context("a field") {
        test("is read as text from a bulk string, a status and a verbatim string only") {
            Fields.textOf(Reply.Bulk(TEXT.encodeToByteString())) shouldBe TEXT
            Fields.textOf(Reply.Status(TEXT)) shouldBe TEXT
            Fields.textOf(Reply.Verbatim(format = "txt", text = TEXT)) shouldBe TEXT
            Fields.textOf(Reply.Integer(1)) shouldBe null
        }

        test("is read as an integer from an integer only") {
            Fields.integerOf(Reply.Integer(1)) shouldBe 1L
            Fields.integerOf(Reply.Status(TEXT)) shouldBe null
        }
    }
})
