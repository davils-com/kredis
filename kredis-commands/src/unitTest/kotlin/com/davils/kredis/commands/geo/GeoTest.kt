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
import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.SECRET_VALUE
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.VALUE_Y
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.Y
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.shouldBeRefused
import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import com.davils.kredis.commands.fixture.success
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val LONGITUDE: Double = 13.5
private const val LATITUDE: Double = 52.5
private const val LONGITUDE_TEXT: String = "13.5"
private const val LATITUDE_TEXT: String = "52.5"
private const val DISTANCE: Double = 0.5
private const val OTHER: Double = 1.5
private const val DISTANCE_TEXT: String = "0.5"
private const val SEARCH: String = "GEOSEARCH"
private const val FROM_MEMBER: String = "FROMMEMBER"
private const val BY_RADIUS: String = "BYRADIUS"
private const val GEODIST: String = "GEODIST"
private val POSITION: GeoPosition = GeoPosition(longitude = LONGITUDE, latitude = LATITUDE)
private val POSITION_REPLY = elements(bulk(LONGITUDE_TEXT), bulk(LATITUDE_TEXT))

private val units: Map<GeoUnit, String> = mapOf(
    GeoUnit.Meters to "m",
    GeoUnit.Kilometers to "km",
    GeoUnit.Miles to "mi",
    GeoUnit.Feet to "ft",
)

class GeoTest : FunSpec({
    context("members") {
        test("adds members under conditions") {
            recorded(Geo.add(KEY_A, listOf(GeoMember(VALUE_X, POSITION))), integer(1)) shouldBe
                Recorded(listOf("GEOADD", A, LONGITUDE_TEXT, LATITUDE_TEXT, X), success(1L))
            recorded(
                Geo.add(
                    key = KEY_A,
                    members = listOf(GeoMember(VALUE_X, POSITION)),
                    condition = Condition.IfAbsent,
                    isCountingChanges = true,
                ),
                integer(1),
            ).words shouldBe listOf("GEOADD", A, "NX", "CH", LONGITUDE_TEXT, LATITUDE_TEXT, X)
        }

        test("reads positions, distances and hashes") {
            recorded(Geo.positions(KEY_A, listOf(VALUE_X, VALUE_Y)), elements(POSITION_REPLY, NIL)) shouldBe
                Recorded(listOf("GEOPOS", A, X, Y), success(listOf(POSITION, null)))
            recorded(Geo.distance(key = KEY_A, from = VALUE_X, to = VALUE_Y), bulk(DISTANCE_TEXT)) shouldBe
                Recorded(listOf(GEODIST, A, X, Y, "m"), success(DISTANCE))
            units.forEach { (unit, token) ->
                recorded(Geo.distance(key = KEY_A, from = VALUE_X, to = VALUE_Y, unit = unit), NIL).words shouldBe
                    listOf(GEODIST, A, X, Y, token)
            }
            recorded(Geo.hashes(KEY_A, listOf(VALUE_X)), elements(bulk("u33"), NIL)).result shouldBe
                success(listOf("u33", null))
        }

        test("refuses NaN as a coordinate") {
            shouldThrow<IllegalArgumentException> {
                Geo.add(KEY_A, listOf(GeoMember(VALUE_X, GeoPosition(longitude = Double.NaN, latitude = LATITUDE))))
            }
        }
    }

    context("searching") {
        test("searches around a member and inside a box") {
            val around = GeoOrigin.Member(VALUE_X)
            val radius = GeoShape.Radius(DISTANCE, GeoUnit.Meters)
            val box = GeoShape.Box(width = DISTANCE, height = DISTANCE, unit = GeoUnit.Miles)

            recorded(Geo.search(KEY_A, around, radius), elements(bulk(Y))) shouldBe
                Recorded(listOf(SEARCH, A, FROM_MEMBER, X, BY_RADIUS, DISTANCE_TEXT, "m"), success(listOf(VALUE_Y)))
            recorded(
                Geo.search(
                    key = KEY_A,
                    origin = GeoOrigin.Position(POSITION),
                    shape = box,
                    order = GeoOrder.Nearest,
                    count = 1,
                ),
                elements(),
            ).words shouldBe listOf(SEARCH, A, "FROMLONLAT", LONGITUDE_TEXT, LATITUDE_TEXT) +
                listOf("BYBOX", DISTANCE_TEXT, DISTANCE_TEXT, "mi", "ASC", "COUNT", "1")
            recorded(Geo.search(key = KEY_A, origin = around, shape = radius, order = GeoOrder.Farthest), elements())
                .words shouldBe listOf(SEARCH, A, FROM_MEMBER, X, BY_RADIUS, DISTANCE_TEXT, "m", "DESC")
        }

        test("answers distances and positions in detail") {
            val match = elements(bulk(Y), bulk(DISTANCE_TEXT), POSITION_REPLY)
            val radius = GeoShape.Radius(DISTANCE, GeoUnit.Feet)

            recorded(Geo.searchWithDetails(KEY_A, GeoOrigin.Member(VALUE_X), radius), elements(match)) shouldBe
                Recorded(
                    listOf(SEARCH, A, FROM_MEMBER, X, BY_RADIUS, DISTANCE_TEXT, "ft", "WITHDIST", "WITHCOORD"),
                    success(listOf(GeoMatch(VALUE_Y, DISTANCE, POSITION))),
                )
        }

        test("refuses malformed matches and positions") {
            val radius = GeoShape.Radius(DISTANCE, GeoUnit.Feet)
            val origin = GeoOrigin.Member(VALUE_X)
            val replies = listOf(
                elements(elements(bulk(Y))),
                elements(elements(integer(1), bulk(DISTANCE_TEXT), POSITION_REPLY)),
                elements(elements(bulk(Y), elements(), POSITION_REPLY)),
                elements(elements(bulk(Y), bulk(DISTANCE_TEXT), elements(bulk(X)))),
                elements(elements(bulk(Y), bulk(DISTANCE_TEXT), elements(bulk(X), bulk(LATITUDE_TEXT)))),
                elements(elements(bulk(Y), bulk(DISTANCE_TEXT), elements(bulk(LONGITUDE_TEXT), bulk(X)))),
            )

            replies.forEach { reply -> recorded(Geo.searchWithDetails(KEY_A, origin, radius), reply).shouldBeRefused() }
            recorded(Geo.positions(KEY_A, listOf(VALUE_X)), elements(elements(bulk(X)))).shouldBeRefused()
        }
    }

    context("values") {
        test("compare every property and never show members") {
            val other = GeoPosition(longitude = OTHER, latitude = LATITUDE)

            POSITION shouldEqualOnly GeoPosition(longitude = LONGITUDE, latitude = LATITUDE)
            POSITION shouldDifferFrom listOf(other, GeoPosition(longitude = LONGITUDE, latitude = OTHER))
            GeoMember(SECRET_VALUE, POSITION) shouldEqualOnly GeoMember(SECRET_VALUE, POSITION)
            GeoMember(SECRET_VALUE, POSITION) shouldDifferFrom listOf(
                GeoMember(VALUE_X, POSITION),
                GeoMember(SECRET_VALUE, other),
            )
            GeoMatch(SECRET_VALUE, DISTANCE, POSITION) shouldEqualOnly GeoMatch(SECRET_VALUE, DISTANCE, POSITION)
            GeoMatch(SECRET_VALUE, DISTANCE, POSITION) shouldDifferFrom listOf(
                GeoMatch(VALUE_X, DISTANCE, POSITION),
                GeoMatch(SECRET_VALUE, OTHER, POSITION),
                GeoMatch(SECRET_VALUE, DISTANCE, other),
            )
            GeoOrigin.Member(SECRET_VALUE) shouldEqualOnly GeoOrigin.Member(SECRET_VALUE)
            GeoOrigin.Member(SECRET_VALUE) shouldDifferFrom listOf(GeoOrigin.Member(VALUE_X))
            GeoOrigin.Position(POSITION) shouldEqualOnly GeoOrigin.Position(POSITION)
            GeoOrigin.Position(POSITION) shouldDifferFrom listOf(GeoOrigin.Position(other))
        }

        test("compare shapes by size and unit") {
            val radius = GeoShape.Radius(DISTANCE, GeoUnit.Meters)
            val box = GeoShape.Box(width = DISTANCE, height = DISTANCE, unit = GeoUnit.Meters)

            radius shouldEqualOnly GeoShape.Radius(DISTANCE, GeoUnit.Meters)
            radius shouldDifferFrom listOf(GeoShape.Radius(OTHER, GeoUnit.Meters))
            radius shouldEqualOnly GeoShape.Radius(DISTANCE, GeoUnit.Meters)
            radius shouldDifferFrom listOf(GeoShape.Radius(DISTANCE, GeoUnit.Feet))
            box shouldEqualOnly GeoShape.Box(width = DISTANCE, height = DISTANCE, unit = GeoUnit.Meters)
            box shouldDifferFrom listOf(
                GeoShape.Box(width = OTHER, height = DISTANCE, unit = GeoUnit.Meters),
                GeoShape.Box(width = DISTANCE, height = OTHER, unit = GeoUnit.Meters),
                GeoShape.Box(width = DISTANCE, height = DISTANCE, unit = GeoUnit.Feet),
            )
        }
    }
})
