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

package com.davils.kredis.scripting

import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.scripting.fixture.Library
import com.davils.kredis.scripting.fixture.Shape
import com.davils.kredis.scripting.fixture.connected
import com.davils.kredis.scripting.fixture.failsWith
import com.davils.kredis.scripting.fixture.protocols
import com.davils.kredis.scripting.fixture.unique
import com.davils.kredis.scripting.fixture.value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe

private const val KEY: String = "function"
private const val WORD: String = "word"

private val WORD_VALUE: Value = Value.of(WORD)

private suspend fun Client.shapes(pattern: String? = null): List<Shape> {
    val listed = execute(Functions.list(pattern))
    return Shape.of(listed.value())
}

class FunctionsIntegrationTest : FunSpec({
    context("Redis functions").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("loads, lists, calls and deletes a library over $protocol") {
                connected(protocol) { client ->
                    val library = Library()
                    client.execute(Functions.load(library.source)).value() shouldBe library.name
                    client.execute(Functions.load(library.source)) failsWith ErrorCode.Generic
                    client.execute(Functions.load(library.source, isReplacing = true)).value() shouldBe library.name
                    client.shapes(library.name) shouldBe listOf(library.shape)
                    client.shapes() shouldContain library.shape
                    val echo = Functions.call(library.echo, Decoders.text, arguments = listOf(WORD_VALUE))
                    client.execute(echo).value() shouldBe WORD
                    val read = Functions.call(
                        function = library.read,
                        decoder = Decoders.nullable(Decoders.text),
                        keys = listOf(unique(KEY)),
                        isReadOnly = true,
                    )
                    client.execute(read).value() shouldBe null
                    val readOnlyEcho = Functions.call(library.echo, Decoders.text, isReadOnly = true)
                    client.execute(readOnlyEcho) failsWith ErrorCode.Generic
                    client.execute(Functions.delete(library.name)).value()
                    client.execute(Functions.delete(library.name)) failsWith ErrorCode.Generic
                    client.shapes() shouldNotContain library.shape
                    client.execute(echo) failsWith ErrorCode.Generic
                }
            }

            test("loads a missing library again before it calls a function over $protocol") {
                connected(protocol) { client ->
                    val library = Library()
                    repeat(2) {
                        val called = client.call(
                            library = library.source,
                            function = library.echo,
                            decoder = Decoders.text,
                            arguments = listOf(WORD_VALUE),
                        )
                        called.value() shouldBe WORD
                        client.shapes(library.name) shouldBe listOf(library.shape)
                    }
                    client.execute(Functions.delete(library.name)).value()
                }
            }

            test("dumps and restores libraries under every policy over $protocol") {
                connected(protocol) { client ->
                    val kept = Library()
                    val other = Library()
                    client.execute(Functions.flush()).value()
                    client.execute(Functions.load(kept.source)).value()
                    val dump = client.execute(Functions.dump()).value()
                    client.execute(Functions.restore(dump)) failsWith ErrorCode.Generic
                    client.execute(Functions.restore(dump, RestorePolicy.Replace)).value()
                    client.shapes() shouldBe listOf(kept.shape)
                    client.execute(Functions.delete(kept.name)).value()
                    client.execute(Functions.load(other.source)).value()
                    client.execute(Functions.restore(dump, RestorePolicy.Append)).value()
                    client.shapes().toSet() shouldBe setOf(kept.shape, other.shape)
                    client.execute(Functions.restore(dump, RestorePolicy.Flush)).value()
                    client.shapes() shouldBe listOf(kept.shape)
                    client.execute(Functions.flush()).value()
                    client.shapes() shouldBe emptyList()
                }
            }

            test("reports that nothing runs when asked to kill over $protocol") {
                connected(protocol) { client ->
                    client.execute(Functions.kill()) failsWith ErrorCode.NotBusy
                    client.execute(Scripts.kill()) failsWith ErrorCode.NotBusy
                }
            }
        }
    }
})
