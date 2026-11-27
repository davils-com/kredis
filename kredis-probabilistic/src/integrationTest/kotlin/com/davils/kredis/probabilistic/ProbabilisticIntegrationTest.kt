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

package com.davils.kredis.probabilistic

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kredis.core.Client
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import com.davils.kredis.probabilistic.bloom.Bloom
import com.davils.kredis.probabilistic.countmin.CountMin
import com.davils.kredis.probabilistic.cuckoo.Cuckoo
import com.davils.kredis.probabilistic.cuckoo.CuckooInsertion
import com.davils.kredis.probabilistic.digest.Digest
import com.davils.kredis.probabilistic.topk.TopK
import com.davils.kredis.probabilistic.topk.TopKItem
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope

private const val RATE: Double = 0.01
private const val CAPACITY: Long = 1_000
private const val WIDTH: Long = 100
private const val DEPTH: Long = 5
private const val TWICE: Long = 2
private const val THRICE: Long = 3
private const val TOP: Long = 2
private const val DECAY: Double = 0.9
private const val HALF: Double = 0.5
private const val TOLERANCE: Double = 0.5
private const val LOW: Double = 0.1
private const val HIGH: Double = 0.9
private const val FIVE: Double = 5.0
private const val COMPRESSION: Long = 100

private val PROTOCOLS: List<Protocol> = listOf(Protocol.Resp3, Protocol.Resp2)
private val A: Value = Value.of("a")
private val B: Value = Value.of("b")
private val C: Value = Value.of("c")
private val names = generateSequence(1) { index -> index + 1 }.iterator()

private fun unique(prefix: String): Key = Key.of("$prefix-${names.next()}-${System.nanoTime()}")

private fun <T> Outcome<T, ClientFailure>.value(): T = shouldBeInstanceOf<Outcome.Success<T>>().value

private suspend fun <R> Client.run(command: Command<R>): R = execute(command).value()

private suspend fun <R> Client.run(outcome: Outcome<Command<R>, ClientFailure>): R =
    outcome.flatMap { command -> execute(command) }.value()

private suspend fun connected(protocol: Protocol, block: suspend (Client) -> Unit) = coroutineScope {
    val owner = CoroutineScope(coroutineContext + Job())
    val client = TestClients.plain(owner, Servers.plain) { this.protocol = protocol }
    try {
        block(client)
    } finally {
        client.close()
        owner.cancel()
    }
}

private suspend fun Client.dumped(dump: (Long) -> Command<FilterChunk>): List<FilterChunk> {
    val chunks = mutableListOf<FilterChunk>()
    var chunk = run(dump(0))
    while (!chunk.isLast) {
        chunks += chunk
        chunk = run(dump(chunk.iterator))
    }
    return chunks
}

class ProbabilisticIntegrationTest : FunSpec({
    context("the server").config(enabledIf = { Docker.isAvailable }) {
        test("loads the probabilistic structures of Redis") {
            Servers.plain.cli("MODULE", "LIST") shouldContain "bf"
        }
    }

    context("a Bloom filter").config(enabledIf = { Docker.isAvailable }) {
        PROTOCOLS.forEach { protocol ->
            test("is reserved, filled, described and restored from its dump over $protocol") {
                connected(protocol) { client ->
                    val key = unique("bloom")
                    val copy = unique("bloom-copy")

                    client.run(Bloom.reserve(key, RATE, CAPACITY) { expansion = TWICE })
                    client.run(Bloom.add(key, A)) shouldBe true
                    client.run(Bloom.add(key, A)) shouldBe false
                    client.run(Bloom.addMany(key, listOf(A, B))) shouldBe listOf(false, true)
                    client.run(Bloom.insert(key, listOf(C)) { isCreating = false }) shouldBe listOf(true)
                    client.run(Bloom.contains(key, A)) shouldBe true
                    client.run(Bloom.containsMany(key, listOf(B, Value.of("z")))) shouldBe listOf(true, false)
                    client.run(Bloom.cardinality(key)) shouldBe THRICE
                    val info = client.run(Bloom.info(key))
                    info.capacity shouldBe CAPACITY
                    info.items shouldBe THRICE
                    info.expansion shouldBe TWICE

                    client.dumped { iterator -> Bloom.dump(key, iterator) }.forEach { chunk ->
                        client.run(Bloom.load(copy, chunk))
                    }
                    client.run(Bloom.containsMany(copy, listOf(A, B, C))) shouldBe listOf(true, true, true)
                }
            }
        }
    }

    context("a cuckoo filter").config(enabledIf = { Docker.isAvailable }) {
        PROTOCOLS.forEach { protocol ->
            test("adds, counts, deletes and restores items over $protocol") {
                connected(protocol) { client ->
                    val key = unique("cuckoo")
                    val copy = unique("cuckoo-copy")

                    client.run(Cuckoo.reserve(key, CAPACITY) { bucketSize = TWICE })
                    client.run(Cuckoo.add(key, A)) shouldBe true
                    client.run(Cuckoo.add(key, A)) shouldBe true
                    client.run(Cuckoo.addIfAbsent(key, A)) shouldBe false
                    client.run(Cuckoo.insertIfAbsent(key, listOf(A, B))) shouldBe
                        listOf(CuckooInsertion.Present, CuckooInsertion.Added)
                    client.run(Cuckoo.insert(key, listOf(C))) shouldBe listOf(true)
                    client.run(Cuckoo.count(key, A)) shouldBe TWICE
                    client.run(Cuckoo.delete(key, A)) shouldBe true
                    client.run(Cuckoo.containsMany(key, listOf(A, B, Value.of("z")))) shouldBe listOf(true, true, false)
                    client.run(Cuckoo.contains(key, C)) shouldBe true
                    val info = client.run(Cuckoo.info(key))
                    info.bucketSize shouldBe TWICE
                    info.deleted shouldBe 1L

                    client.dumped { iterator -> Cuckoo.dump(key, iterator) }.forEach { chunk ->
                        client.run(Cuckoo.load(copy, chunk))
                    }
                    client.run(Cuckoo.containsMany(copy, listOf(A, B, C))) shouldBe listOf(true, true, true)
                }
            }
        }
    }

    context("a count-min sketch").config(enabledIf = { Docker.isAvailable }) {
        PROTOCOLS.forEach { protocol ->
            test("counts items and merges sketches with weights over $protocol") {
                connected(protocol) { client ->
                    val first = unique("cms")
                    val second = unique("cms")
                    val merged = unique("cms-merged")

                    client.run(CountMin.createByDimensions(first, width = WIDTH, depth = DEPTH))
                    client.run(CountMin.createByDimensions(second, width = WIDTH, depth = DEPTH))
                    client.run(CountMin.createByDimensions(merged, width = WIDTH, depth = DEPTH))
                    client.run(CountMin.createByProbability(unique("cms-prob"), error = RATE, probability = RATE))
                    client.run(CountMin.increment(first, mapOf(A to 1, B to TWICE))) shouldBe listOf(1L, TWICE)
                    client.run(CountMin.increment(second, mapOf(A to 1)))
                    client.run(CountMin.merge(merged, listOf(first, second), weights = listOf(1, TWICE)))
                    client.run(CountMin.query(merged, listOf(A, B, C))) shouldBe listOf(THRICE, TWICE, 0L)
                    val info = client.run(CountMin.info(merged))
                    info.width shouldBe WIDTH
                    info.depth shouldBe DEPTH
                    info.count shouldBe FIVE.toLong()
                }
            }
        }
    }

    context("a top-k").config(enabledIf = { Docker.isAvailable }) {
        PROTOCOLS.forEach { protocol ->
            test("keeps the most frequent items over $protocol") {
                connected(protocol) { client ->
                    val key = unique("topk")

                    client.run(TopK.reserve(key, TOP) { shape(width = WIDTH, depth = DEPTH, decay = DECAY) })
                    client.run(TopK.add(key, listOf(A, B, A))) shouldBe listOf(null, null, null)
                    client.run(TopK.increment(key, mapOf(C to THRICE))) shouldBe listOf(B)
                    client.run(TopK.contains(key, listOf(A, B, C))) shouldBe listOf(true, false, true)
                    client.run(TopK.items(key)) shouldContainAll listOf(TopKItem(C, THRICE), TopKItem(A, TWICE))
                    val info = client.run(TopK.info(key))
                    info.k shouldBe TOP
                    info.width shouldBe WIDTH
                    info.decay shouldBe (DECAY plusOrMinus LOW)
                }
            }
        }
    }

    context("a t-digest").config(enabledIf = { Docker.isAvailable }) {
        PROTOCOLS.forEach { protocol ->
            test("estimates ranks and quantiles over $protocol") {
                connected(protocol) { client ->
                    val key = unique("digest")
                    val other = unique("digest")
                    val merged = unique("digest-merged")
                    val values = (1..9).map(Int::toDouble)

                    client.run(Digest.create(key, COMPRESSION))
                    client.run(Digest.create(other))
                    client.run(Digest.add(key, values))
                    client.run(Digest.add(other, listOf(FIVE)))
                    client.run(Digest.min(key)) shouldBe 1.0
                    client.run(Digest.max(key)) shouldBe values.last()
                    client.run(Digest.quantiles(key, listOf(HALF))).single() shouldBe (FIVE plusOrMinus TOLERANCE)
                    client.run(Digest.cumulative(key, listOf(FIVE))).single() shouldBe (HALF plusOrMinus LOW)
                    client.run(Digest.ranks(key, listOf(1.0))) shouldBe listOf(0L)
                    client.run(Digest.ranks(key, listOf(values.last()), isReversed = true)) shouldBe listOf(0L)
                    client.run(Digest.valuesAt(key, listOf(0))) shouldBe listOf(1.0)
                    client.run(Digest.valuesAt(key, listOf(0), isReversed = true)) shouldBe listOf(values.last())
                    client.run(Digest.trimmedMean(key, low = LOW, high = HIGH)) shouldBe (FIVE plusOrMinus TOLERANCE)
                    client.run(Digest.merge(merged, listOf(key, other)) { compression = COMPRESSION })
                    val info = client.run(Digest.info(merged))
                    info.compression shouldBe COMPRESSION
                    info.observations shouldBe values.size.toLong() + 1
                    client.run(Digest.reset(merged))
                    client.run(Digest.min(merged)).isNaN() shouldBe true
                }
            }
        }
    }
})
