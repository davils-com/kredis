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

package com.davils.kredis.patterns.fixture

import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.RecordedCommand
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

val LOADING: Reply = Reply.Error("LOADING the data set")

val LOADING_FAILURE: ClientFailure = ClientFailure.Server(code = ErrorCode.Loading, detail = "LOADING the data set")

val RecordedCommand.argv: List<String> get() = arguments.drop(keys.size + 2)

@OptIn(ExperimentalCoroutinesApi::class)
fun TestCoroutineScheduler.since(start: Long): Duration = (currentTime - start).milliseconds

fun integers(vararg values: Long): Reply = Reply.Elements(values.map(Reply::Integer))

fun bulk(text: String): Reply = Reply.Bulk(text.encodeToByteString())

fun bulks(vararg texts: String): Reply = Reply.Elements(texts.map(::bulk))

fun elements(vararg items: Reply): Reply = Reply.Elements(items.toList())

fun <T : Any> checkEquality(same: () -> T, vararg others: T) {
    val first = same()
    val second = same()
    first shouldBe second
    first.hashCode() shouldBe second.hashCode()
    first.toString() shouldBe second.toString()
    first.equals(Any()) shouldBe false
    others.forEach { other -> first shouldNotBe other }
}
