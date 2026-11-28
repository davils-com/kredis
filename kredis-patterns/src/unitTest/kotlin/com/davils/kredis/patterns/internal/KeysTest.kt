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

package com.davils.kredis.patterns.internal

import com.davils.kredis.core.command.Key
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.queue.QueueBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll

private const val PREFIX: String = "kredis:lock:"
private const val OPEN: Char = '{'
private const val CLOSE: Char = '}'

private val PIECES: List<String> = listOf("a", "7", ":", "{", "}", "{}", "é", "\uD83D\uDE00", "\uD800", "\uDC00")

private val NAMES: Arb<String> = Arb.list(Arb.element(PIECES), 0..12).map { pieces -> pieces.joinToString("") }

private fun hashTagOf(key: Key): String? {
    val text = key.text
    val start = text.indexOf(OPEN)
    val end = text.indexOf(CLOSE, startIndex = start + 1)
    val isTagged = start >= 0 && end > start + 1
    return text.substring(startIndex = start + 1, endIndex = end).takeIf { isTagged }
}

private fun isLockName(name: String): Boolean {
    val input = KeyInput(key = name, code = ViolationCodes.INVALID_LOCK_NAME, isTag = true)
    return input.refusal("lock") == null
}

private fun isQueueName(name: String): Boolean {
    val builder = QueueBuilder()
    builder.name = name
    builder.consumer = "worker"
    return builder.validate().isValid
}

private fun isWellFormed(text: String): Boolean = text.encodeToByteArray().decodeToString() == text

class KeysTest : FunSpec({
    context("the keys of a lock") {
        test("share the name as their one hash tag for every name a lock accepts") {
            checkAll(NAMES) { name ->
                val keys = LockKeys(PREFIX, name)
                val tags = listOf(keys.lock, keys.fence, keys.channel).map(::hashTagOf)

                if (isLockName(name)) {
                    tags shouldBe List(tags.size) { name }
                    isWellFormed(name) shouldBe true
                }
            }
        }

        test("refuse names with braces or unpaired surrogates") {
            listOf("}x", "a{b}", "{", "}", "a\uD800", "\uDC00b").forEach { name ->
                isLockName(name) shouldBe false
            }
            isLockName("a:\uD83D\uDE00") shouldBe true
        }
    }

    context("the keys of a queue") {
        test("share the name as their one hash tag for every name a queue accepts") {
            checkAll(NAMES) { name ->
                val keys = QueueKeys(PREFIX, name)
                val tags = listOf(keys.stream, keys.dead).map(::hashTagOf)

                if (isQueueName(name)) {
                    tags shouldBe List(tags.size) { name }
                    isWellFormed(name) shouldBe true
                }
            }
        }

        test("refuse names with braces or unpaired surrogates") {
            listOf("}jobs", "jo{bs}", "jobs\uD800").forEach { name ->
                isQueueName(name) shouldBe false
            }
        }
    }
})
