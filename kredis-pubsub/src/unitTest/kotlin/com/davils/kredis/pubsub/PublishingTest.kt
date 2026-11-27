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

package com.davils.kredis.pubsub

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.encodeToByteString

private const val NEWS: String = "news"
private const val PUBSUB: String = "PUBSUB"
private const val PATTERN: String = "n*"
private const val PAYLOAD: String = "x"
private val NEWS_KEY: Key = Key.of(NEWS)
private val ONE: Reply = Reply.Integer(1)

class PublishingTest : FunSpec({
    context("publishing").config(coroutineTestScope = true) {
        test("publishes to channels and shards") {
            val fake = FakeCommands { ONE }

            fake.execute(Publishing.publish(NEWS_KEY, Value.of(PAYLOAD))) shouldBe Outcome.Success(1L)
            fake.execute(Publishing.publishShard(NEWS_KEY, Value.of(PAYLOAD)))

            fake.commands.map { command -> command.words } shouldBe listOf(
                listOf("PUBLISH", NEWS, PAYLOAD),
                listOf("SPUBLISH", NEWS, PAYLOAD),
            )
            fake.commands.map { command -> command.keys } shouldBe listOf(emptyList(), listOf(NEWS))
            Publishing.publish(NEWS_KEY, Value.of(PAYLOAD)).safety shouldBe Safety.Unsafe
        }

        test("inspects channels, subscribers and patterns") {
            val news = Reply.Bulk(NEWS.encodeToByteString())
            val channels = FakeCommands { Reply.Elements(listOf(news)) }
            val counts = FakeCommands { Reply.Elements(listOf(news, ONE)) }
            val patterns = FakeCommands { ONE }

            channels.execute(Publishing.channels(PATTERN)) shouldBe Outcome.Success(listOf(NEWS_KEY))
            channels.execute(Publishing.channels())
            channels.execute(Publishing.shardChannels(PATTERN))
            channels.execute(Publishing.shardChannels())
            counts.execute(Publishing.subscribers(listOf(NEWS_KEY))) shouldBe Outcome.Success(mapOf(NEWS_KEY to 1L))
            counts.execute(Publishing.shardSubscribers(listOf(NEWS_KEY))) shouldBe
                Outcome.Success(mapOf(NEWS_KEY to 1L))
            patterns.execute(Publishing.patterns()) shouldBe Outcome.Success(1L)

            channels.commands.map { command -> command.words } shouldBe listOf(
                listOf(PUBSUB, "CHANNELS", PATTERN),
                listOf(PUBSUB, "CHANNELS"),
                listOf(PUBSUB, "SHARDCHANNELS", PATTERN),
                listOf(PUBSUB, "SHARDCHANNELS"),
            )
            counts.commands.map { command -> command.words } shouldBe listOf(
                listOf(PUBSUB, "NUMSUB", NEWS),
                listOf(PUBSUB, "SHARDNUMSUB", NEWS),
            )
            patterns.last?.words shouldBe listOf(PUBSUB, "NUMPAT")
            Publishing.patterns().safety shouldBe Safety.ReadOnly
        }
    }
})
