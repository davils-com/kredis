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

package com.davils.kredis.commands.geo

import com.davils.kredis.commands.Condition
import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

private const val KEY: String = "geo"
private const val PALERMO_LONGITUDE: Double = 13.361389
private const val PALERMO_LATITUDE: Double = 38.115556
private const val CATANIA_LONGITUDE: Double = 15.087269
private const val CATANIA_LATITUDE: Double = 37.502669
private const val ORIGIN_LONGITUDE: Double = 15.0
private const val ORIGIN_LATITUDE: Double = 37.0
private const val DISTANCE_METERS: Double = 166_274.1516
private const val DISTANCE_KILOMETERS: Double = 166.2742
private const val ORIGIN_TO_CATANIA: Double = 56.4413
private const val ORIGIN_TO_PALERMO: Double = 190.4424
private const val NEAR: Double = 100.0
private const val FAR: Double = 200.0
private const val BOX: Double = 400.0
private const val POSITION_TOLERANCE: Double = 1e-5
private const val DISTANCE_TOLERANCE: Double = 1e-3
private const val PALERMO_HASH: String = "sqc8b49rny0"
private const val CATANIA_HASH: String = "sqdtr74hyu0"

private val PALERMO: Value = Value.of("palermo")
private val CATANIA: Value = Value.of("catania")
private val MISSING: Value = Value.of("missing")
private val PALERMO_POSITION: GeoPosition = GeoPosition(longitude = PALERMO_LONGITUDE, latitude = PALERMO_LATITUDE)
private val CATANIA_POSITION: GeoPosition = GeoPosition(longitude = CATANIA_LONGITUDE, latitude = CATANIA_LATITUDE)
private val ORIGIN_POSITION: GeoPosition = GeoPosition(longitude = ORIGIN_LONGITUDE, latitude = ORIGIN_LATITUDE)
private val ORIGIN: GeoOrigin = GeoOrigin.Position(ORIGIN_POSITION)

private fun GeoPosition?.shouldBeNear(expected: GeoPosition) {
    val position = shouldNotBeNull()
    position.longitude shouldBe (expected.longitude plusOrMinus POSITION_TOLERANCE)
    position.latitude shouldBe (expected.latitude plusOrMinus POSITION_TOLERANCE)
}

private suspend fun placed(client: Client): Key {
    val key = unique(KEY)
    val members = listOf(GeoMember(PALERMO, PALERMO_POSITION), GeoMember(CATANIA, CATANIA_POSITION))
    client.execute(Geo.add(key, members)).value() shouldBe 2L
    return key
}

class GeoIntegrationTest : FunSpec({
    context("geo with search by shape and origin, distance and position").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("adds members under conditions and reads their positions over $protocol") {
                connected(protocol) { client ->
                    val key = placed(client)
                    val moved = listOf(GeoMember(PALERMO, CATANIA_POSITION))
                    client.execute(Geo.add(key, moved, Condition.IfAbsent)).value() shouldBe 0L
                    val fresh = listOf(GeoMember(MISSING, PALERMO_POSITION))
                    client.execute(Geo.add(key, fresh, Condition.IfPresent)).value() shouldBe 0L
                    val counted = Geo.add(
                        key = key,
                        members = moved,
                        condition = Condition.IfPresent,
                        isCountingChanges = true,
                    )
                    client.execute(counted).value() shouldBe 1L
                    val back = listOf(GeoMember(PALERMO, PALERMO_POSITION))
                    client.execute(Geo.add(key, back)).value() shouldBe 0L
                    val positions = client.execute(Geo.positions(key, listOf(PALERMO, MISSING, CATANIA))).value()
                    positions[0].shouldBeNear(PALERMO_POSITION)
                    positions[1] shouldBe null
                    positions[2].shouldBeNear(CATANIA_POSITION)
                    client.execute(Geo.hashes(key, listOf(PALERMO, CATANIA, MISSING))).value() shouldBe
                        listOf(PALERMO_HASH, CATANIA_HASH, null)
                }
            }

            test("measures the distance between members over $protocol") {
                connected(protocol) { client ->
                    val key = placed(client)
                    val meters = client.execute(Geo.distance(key, from = PALERMO, to = CATANIA)).value()
                    meters shouldBe (DISTANCE_METERS plusOrMinus DISTANCE_TOLERANCE)
                    val kilometers = Geo.distance(key = key, from = PALERMO, to = CATANIA, unit = GeoUnit.Kilometers)
                    client.execute(kilometers).value() shouldBe (DISTANCE_KILOMETERS plusOrMinus DISTANCE_TOLERANCE)
                    client.execute(Geo.distance(key, from = PALERMO, to = MISSING)).value() shouldBe null
                }
            }

            test("searches by radius and by box from a member or a position over $protocol") {
                connected(protocol) { client ->
                    val key = placed(client)
                    val near = GeoShape.Radius(NEAR, GeoUnit.Kilometers)
                    client.execute(Geo.search(key, ORIGIN, near)).value() shouldBe listOf(CATANIA)
                    val far = GeoShape.Radius(FAR, GeoUnit.Kilometers)
                    val farthest = Geo.search(key = key, origin = ORIGIN, shape = far, order = GeoOrder.Farthest)
                    client.execute(farthest).value() shouldBe listOf(PALERMO, CATANIA)
                    val nearest = Geo.search(
                        key = key,
                        origin = ORIGIN,
                        shape = far,
                        order = GeoOrder.Nearest,
                        count = 1,
                    )
                    client.execute(nearest).value() shouldBe listOf(CATANIA)
                    val box = GeoShape.Box(width = BOX, height = BOX, unit = GeoUnit.Kilometers)
                    val fromMember = Geo.search(
                        key = key,
                        origin = GeoOrigin.Member(PALERMO),
                        shape = box,
                        order = GeoOrder.Nearest,
                    )
                    client.execute(fromMember).value() shouldBe listOf(PALERMO, CATANIA)
                    val nothing = GeoShape.Radius(1.0, GeoUnit.Meters)
                    client.execute(Geo.search(key, ORIGIN, nothing)).value() shouldBe emptyList()
                }
            }

            test("searches with the distance and position of every match over $protocol") {
                connected(protocol) { client ->
                    val key = placed(client)
                    val far = GeoShape.Radius(FAR, GeoUnit.Kilometers)
                    val detailed = Geo.searchWithDetails(
                        key = key,
                        origin = ORIGIN,
                        shape = far,
                        order = GeoOrder.Nearest,
                    )
                    val matches = client.execute(detailed).value()
                    matches.map(GeoMatch::value) shouldBe listOf(CATANIA, PALERMO)
                    matches[0].distance shouldBe (ORIGIN_TO_CATANIA plusOrMinus DISTANCE_TOLERANCE)
                    matches[1].distance shouldBe (ORIGIN_TO_PALERMO plusOrMinus DISTANCE_TOLERANCE)
                    matches[0].position.shouldBeNear(CATANIA_POSITION)
                    matches[1].position.shouldBeNear(PALERMO_POSITION)
                    val miles = GeoShape.Box(width = BOX, height = BOX, unit = GeoUnit.Miles)
                    val closest = Geo.searchWithDetails(
                        key = key,
                        origin = GeoOrigin.Member(CATANIA),
                        shape = miles,
                        count = 1,
                    )
                    val found = client.execute(closest).value()
                    found.map(GeoMatch::value) shouldBe listOf(CATANIA)
                }
            }
        }
    }
})
