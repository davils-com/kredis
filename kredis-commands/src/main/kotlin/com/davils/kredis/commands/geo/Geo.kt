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
import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.condition
import com.davils.kredis.commands.internal.counted
import com.davils.kredis.commands.internal.flag
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders

/**
 * The commands of geo indexes, which are sorted sets scored by position: `GEOADD`, `GEOPOS`, `GEODIST`, `GEOHASH`
 * and `GEOSEARCH`. Every function only builds a command; run it through any `Commands`. Coordinates, radii and
 * sizes are doubles; NaN is refused with an `IllegalArgumentException` when the command is built.
 *
 * @since 1.0.0
 */
public object Geo {
    private const val SEARCH: String = "GEOSEARCH"

    /**
     * `GEOADD`: adds [members] to the index under [key], or moves them.
     *
     * @param key the key.
     * @param members the members and their positions; Redis refuses an empty list.
     * @param condition whether only new or only existing members are written.
     * @param isCountingChanges whether the answer counts moved members too, as `CH` does.
     * @return the command, which decodes how many members were added, or changed with [isCountingChanges].
     * @throws IllegalArgumentException if a coordinate is NaN.
     * @since 1.0.0
     */
    public fun add(
        key: Key,
        members: List<GeoMember>,
        condition: Condition = Condition.Always,
        isCountingChanges: Boolean = false,
    ): Command<Long> = command("GEOADD", Decoders.integer, Safety.Idempotent) {
        key(key)
        condition(condition)
        flag("CH", isCountingChanges)
        members.forEach { member ->
            located(member.position)
            value(member.value)
        }
    }

    /**
     * `GEOPOS`: the positions of [members].
     *
     * @param key the key.
     * @param members the members.
     * @return the command, which decodes one position per member, `null` for a missing member.
     * @since 1.0.0
     */
    public fun positions(key: Key, members: List<Value>): Command<List<GeoPosition?>> =
        command("GEOPOS", GeoDecoders.positions, Safety.ReadOnly) {
            key(key)
            values(members)
        }

    /**
     * `GEODIST`: the distance between [from] and [to].
     *
     * @param key the key.
     * @param from one member.
     * @param to the other member.
     * @param unit the unit of the distance.
     * @return the command, which decodes the distance or `null` when a member is missing.
     * @since 1.0.0
     */
    public fun distance(key: Key, from: Value, to: Value, unit: GeoUnit = GeoUnit.Meters): Command<Double?> =
        command("GEODIST", ValueDecoders.nullableDecimal, Safety.ReadOnly) {
            key(key)
            value(from)
            value(to)
            token(tokenOf(unit))
        }

    /**
     * `GEOHASH`: the geohashes of [members].
     *
     * @param key the key.
     * @param members the members.
     * @return the command, which decodes one geohash of eleven characters per member, `null` for a missing member.
     * @since 1.0.0
     */
    public fun hashes(key: Key, members: List<Value>): Command<List<String?>> =
        command("GEOHASH", ValueDecoders.nullableTexts, Safety.ReadOnly) {
            key(key)
            values(members)
        }

    /**
     * `GEOSEARCH`: the members within [shape] around [origin].
     *
     * @param key the key.
     * @param origin where the search starts from.
     * @param shape the area searched.
     * @param order the order of the members, or `null` for no order.
     * @param count how many members at most, or `null` for all.
     * @return the command, which decodes the members.
     * @throws IllegalArgumentException if a coordinate or a size is NaN.
     * @since 1.0.0
     */
    public fun search(
        key: Key,
        origin: GeoOrigin,
        shape: GeoShape,
        order: GeoOrder? = null,
        count: Long? = null,
    ): Command<List<Value>> = searched(
        key = key,
        origin = origin,
        shape = shape,
        order = order,
        count = count,
        decoder = ValueDecoders.values,
        isDetailed = false,
    )

    /**
     * `GEOSEARCH … WITHDIST WITHCOORD`: the members within [shape] around [origin], with distances and positions.
     *
     * @param key the key.
     * @param origin where the search starts from.
     * @param shape the area searched.
     * @param order the order of the members, or `null` for no order.
     * @param count how many members at most, or `null` for all.
     * @return the command, which decodes the members with their distances in the unit of [shape] and positions.
     * @throws IllegalArgumentException if a coordinate or a size is NaN.
     * @since 1.0.0
     */
    public fun searchWithDetails(
        key: Key,
        origin: GeoOrigin,
        shape: GeoShape,
        order: GeoOrder? = null,
        count: Long? = null,
    ): Command<List<GeoMatch>> = searched(
        key = key,
        origin = origin,
        shape = shape,
        order = order,
        count = count,
        decoder = GeoDecoders.matches,
        isDetailed = true,
    )

    private fun <T> searched(
        key: Key,
        origin: GeoOrigin,
        shape: GeoShape,
        order: GeoOrder?,
        count: Long?,
        decoder: Decoder<T>,
        isDetailed: Boolean,
    ): Command<T> = command(SEARCH, decoder, Safety.ReadOnly) {
        key(key)
        from(origin)
        within(shape)
        order?.let { present -> token(tokenOf(present)) }
        count?.let { present -> counted(present) }
        flag("WITHDIST", isDetailed)
        flag("WITHCOORD", isDetailed)
    }

    private fun CommandBuilder.located(position: GeoPosition) {
        number(position.longitude)
        number(position.latitude)
    }

    private fun CommandBuilder.from(origin: GeoOrigin) {
        when (origin) {
            is GeoOrigin.Member -> {
                token("FROMMEMBER")
                value(origin.value)
            }

            is GeoOrigin.Position -> {
                token("FROMLONLAT")
                located(origin.position)
            }
        }
    }

    private fun CommandBuilder.within(shape: GeoShape) {
        when (shape) {
            is GeoShape.Radius -> {
                token("BYRADIUS")
                number(shape.radius)
            }

            is GeoShape.Box -> {
                token("BYBOX")
                number(shape.width)
                number(shape.height)
            }
        }
        token(tokenOf(shape.unit))
    }

    private fun tokenOf(unit: GeoUnit): String = when (unit) {
        GeoUnit.Meters -> "m"
        GeoUnit.Kilometers -> "km"
        GeoUnit.Miles -> "mi"
        GeoUnit.Feet -> "ft"
    }

    private fun tokenOf(order: GeoOrder): String = when (order) {
        GeoOrder.Nearest -> "ASC"
        GeoOrder.Farthest -> "DESC"
    }
}
