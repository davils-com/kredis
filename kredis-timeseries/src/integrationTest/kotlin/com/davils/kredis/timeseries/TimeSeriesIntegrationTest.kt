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

package com.davils.kredis.timeseries

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kredis.core.Client
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import com.davils.kredis.timeseries.filter.among
import com.davils.kredis.timeseries.filter.equalTo
import com.davils.kredis.timeseries.filter.present
import com.davils.kredis.timeseries.model.SeriesRule
import com.davils.kredis.timeseries.model.SeriesSample
import com.davils.kredis.timeseries.option.SeriesAggregation
import com.davils.kredis.timeseries.option.SeriesBound
import com.davils.kredis.timeseries.option.SeriesDuplicatePolicy
import com.davils.kredis.timeseries.option.SeriesLabels
import com.davils.kredis.timeseries.option.SeriesTimestamp
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val FIRST: Long = 1_000
private const val SECOND: Long = 1_500
private const val THIRD: Long = 2_000
private const val ONE: Double = 1.0
private const val TWO: Double = 2.0
private const val THREE: Double = 3.0
private const val AVERAGE: Double = 1.5
private const val REGION: String = "region"
private const val KIND: String = "kind"
private const val RUN: String = "run"
private const val EU: String = "eu"
private const val US: String = "us"

private val PROTOCOLS: List<Protocol> = listOf(Protocol.Resp3, Protocol.Resp2)
private val names = generateSequence(1) { index -> index + 1 }.iterator()

private fun unique(prefix: String): String = "$prefix-${names.next()}-${System.nanoTime()}"

private fun at(millis: Long): Instant = Instant.fromEpochMilliseconds(millis)

private fun <T> Outcome<T, ClientFailure>.value(): T = shouldBeInstanceOf<Outcome.Success<T>>().value

private suspend fun <R> Client.run(command: Command<R>): R = execute(command).value()

private suspend fun <R> Client.run(outcome: Outcome<Command<R>, ClientFailure>): R =
    outcome.flatMap { command -> execute(command) }.value()

private fun exists(key: Key): Command<Long> = command("EXISTS", Decoders.integer, Safety.ReadOnly) { key(key) }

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

class TimeSeriesIntegrationTest : FunSpec({
    context("the server").config(enabledIf = { Docker.isAvailable }) {
        test("loads the time series of Redis") {
            Servers.plain.cli("MODULE", "LIST") shouldContain "timeseries"
        }
    }

    context("a series").config(enabledIf = { Docker.isAvailable }) {
        PROTOCOLS.forEach { protocol ->
            test("is created, written, read and described over $protocol") {
                connected(protocol) { client ->
                    val run = unique(RUN)
                    val key = Key.of(unique("series"))
                    val missing = Key.of(unique("missing"))

                    client.run(
                        TimeSeries.create(key) {
                            retention = 1.minutes
                            duplicatePolicy = SeriesDuplicatePolicy.Last
                            label(name = REGION, value = EU)
                            label(name = RUN, value = run)
                        },
                    )
                    client.run(TimeSeries.add(key, ONE, SeriesTimestamp.At(at(FIRST)))) shouldBe at(FIRST)
                    val summed = TimeSeries.add(
                        key = key,
                        value = ONE,
                        timestamp = SeriesTimestamp.At(at(FIRST)),
                        onDuplicate = SeriesDuplicatePolicy.Sum,
                    )
                    client.run(summed) shouldBe at(FIRST)
                    val written = client.run(
                        TimeSeries.addMany(
                            listOf(key to SeriesSample(at(SECOND), TWO), missing to SeriesSample(at(FIRST), ONE)),
                        ),
                    )
                    written.first() shouldBe Outcome.Success(at(SECOND))
                    written.last().shouldBeInstanceOf<Outcome.Failure<ClientFailure.Server>>()
                    client.run(TimeSeries.increment(key, ONE, SeriesTimestamp.At(at(THIRD)))) shouldBe at(THIRD)
                    client.run(TimeSeries.decrement(key, ONE, SeriesTimestamp.At(at(THIRD)))) shouldBe at(THIRD)

                    client.run(TimeSeries.latest(key)) shouldBe SeriesSample(at(THIRD), TWO)
                    client.run(TimeSeries.range(key)) shouldBe listOf(
                        SeriesSample(at(FIRST), TWO),
                        SeriesSample(at(SECOND), TWO),
                        SeriesSample(at(THIRD), TWO),
                    )
                    client.run(TimeSeries.range(key, isReversed = true) { count = 1 }) shouldBe
                        listOf(SeriesSample(at(THIRD), TWO))
                    client.run(TimeSeries.range(key) { values(0.0..ONE) }) shouldBe emptyList()
                    val info = client.run(TimeSeries.info(key))
                    info.totalSamples shouldBe THREE.toLong()
                    info.firstTimestamp shouldBe at(FIRST)
                    info.lastTimestamp shouldBe at(THIRD)
                    info.retention shouldBe 1.minutes
                    info.labels shouldBe mapOf(REGION to EU, RUN to run)
                    client.run(
                        TimeSeries.delete(key, from = SeriesBound.At(at(FIRST)), to = SeriesBound.At(at(SECOND))),
                    ) shouldBe
                        2L
                    client.run(TimeSeries.alter(key) { label(name = RUN, value = run) })
                    client.run(TimeSeries.info(key)).labels shouldBe mapOf(RUN to run)
                }
            }

            test("are read together through label filters over $protocol") {
                connected(protocol) { client ->
                    val run = unique(RUN)
                    val europe = Key.of(unique("eu"))
                    val america = Key.of(unique("us"))
                    listOf(europe to EU, america to US).forEach { (key, region) ->
                        client.run(
                            TimeSeries.create(key) {
                                label(name = REGION, value = region)
                                label(name = KIND, value = "temperature")
                                label(name = RUN, value = run)
                            },
                        )
                        client.run(TimeSeries.add(key, ONE, SeriesTimestamp.At(at(FIRST))))
                    }
                    client.run(TimeSeries.add(america, THREE, SeriesTimestamp.At(at(SECOND))))
                    val filters = listOf(RUN equalTo run, present(KIND))

                    client.run(TimeSeries.keys(filters)) shouldContainExactlyInAnyOrder listOf(europe, america)
                    client.run(
                        TimeSeries.keys(listOf(RUN equalTo run, REGION among listOf(EU))),
                    ) shouldBe listOf(europe)
                    val latest = client.run(
                        TimeSeries.latestOf(filters, labels = SeriesLabels.Selected(listOf(REGION))),
                    )
                    latest.associate { entry -> entry.key to entry.labels } shouldBe
                        mapOf(europe to mapOf(REGION to EU), america to mapOf(REGION to US))
                    latest.single { entry -> entry.key == america }.sample shouldBe SeriesSample(at(SECOND), THREE)
                    val ranges = client.run(TimeSeries.ranges(filters) { labels = SeriesLabels.All })
                    ranges.single { series -> series.key == america }.samples.size shouldBe 2
                    ranges.single { series -> series.key == europe }.labels[REGION] shouldBe EU
                    val grouped = client.run(TimeSeries.ranges(filters) { groupBy(REGION, SeriesAggregation.Max) })
                    grouped.map { series -> series.key } shouldContainExactlyInAnyOrder
                        listOf(Key.of("$REGION=$EU"), Key.of("$REGION=$US"))
                    val aggregated = client.run(
                        TimeSeries.ranges(filters, isReversed = true) {
                            aggregate(SeriesAggregation.Sum, 1.seconds)
                        },
                    )
                    aggregated.single { series -> series.key == america }.samples shouldBe
                        listOf(SeriesSample(at(FIRST), ONE + THREE))
                }
            }

            test("is compacted by a rule over $protocol") {
                connected(protocol) { client ->
                    val source = Key.of(unique("raw"))
                    val destination = Key.of(unique("compacted"))
                    client.run(TimeSeries.create(source))
                    client.run(TimeSeries.create(destination))

                    client.run(
                        TimeSeries.createRule(
                            source = source,
                            destination = destination,
                            aggregation = SeriesAggregation.Average,
                            bucket = 1.seconds,
                        ),
                    )
                    listOf(FIRST to ONE, SECOND to TWO, THIRD to THREE).forEach { (millis, value) ->
                        client.run(TimeSeries.add(source, value, SeriesTimestamp.At(at(millis))))
                    }

                    client.run(TimeSeries.range(destination)) shouldBe listOf(SeriesSample(at(FIRST), AVERAGE))
                    client.run(TimeSeries.info(source)).rules shouldBe
                        listOf(SeriesRule(destination, 1.seconds, SeriesAggregation.Average))
                    client.run(TimeSeries.deleteRule(source = source, destination = destination))
                    client.run(TimeSeries.info(source)).rules shouldBe emptyList()
                }
            }
        }
    }

    context("a label that spells a keyword").config(enabledIf = { Docker.isAvailable }) {
        test("is refused before anything reaches the server") {
            connected(Protocol.Resp3) { client ->
                val key = Key.of(unique("refused"))

                val created = TimeSeries.create(key) { label(name = REGION, value = "RETENTION") }
                val selected = TimeSeries.ranges(
                    listOf(REGION equalTo EU),
                ) { labels = SeriesLabels.Selected(listOf("FILTER")) }
                val filtered = TimeSeries.keys(listOf(REGION equalTo "eu) | (x"))

                listOf(created, selected, filtered).forEach { outcome ->
                    outcome
                        .flatMap { command -> client.execute(command) }
                        .shouldBeInstanceOf<Outcome.Failure<ClientFailure.Invalid>>()
                }
                client.run(exists(key)) shouldBe 0L
            }
        }
    }
})
