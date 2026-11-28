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

package com.davils.kredis.pubsub.internal

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.pubsub.Message
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val HIDDEN: String = "secret-channel"
private const val MAX_PARTS: Int = 6
private const val MAX_BYTES: Int = 16

private fun bulk(text: String): Reply = Reply.Bulk(text.encodeToByteString())

class PushesTest : FunSpec({
    context("a push") {
        test("becomes a message of its topic") {
            val delivery = Pushes.delivery(Reply.Push(listOf(bulk("message"), bulk(HIDDEN), bulk("x"))))

            delivery?.topic shouldBe Topic(TopicKind.Channel, HIDDEN.encodeToByteString())
            delivery?.message shouldBe Message.Published(Key.of(HIDDEN), Value.of("x"))
        }

        test("of any shape never breaks the reading") {
            val parts = Arb.list(Arb.byteArray(Arb.int(0..MAX_BYTES), Arb.byte()), 0..MAX_PARTS)
            checkAll(parts) { found ->
                val push = Reply.Push(found.map { bytes -> Reply.Bulk(ByteString(bytes)) })
                Pushes.delivery(push)
            }
            Pushes.delivery(Reply.Push(listOf(bulk("message"), Reply.Nil, bulk("x")))).shouldBeNull()
        }
    }

    context("a topic") {
        test("hides its name") {
            val topic = Topic(TopicKind.Pattern, HIDDEN.encodeToByteString())

            topic.toString() shouldNotContain HIDDEN
            topic.toString() shouldBe "Topic(Pattern, 14 bytes)"
        }
    }
})
