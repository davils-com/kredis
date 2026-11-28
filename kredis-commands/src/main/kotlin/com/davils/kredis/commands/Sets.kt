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

package com.davils.kredis.commands

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders

/**
 * The commands of sets: `SADD`, `SMEMBERS`, `SISMEMBER`, `SINTER`, `SUNION` and the like. Every function only builds
 * a command; run it through any `Commands`. Iterate a large set with `Scans.set`.
 *
 * @since 1.0.0
 */
public object Sets {
    /**
     * `SADD`: adds [members] to the set under [key].
     *
     * @param key the key.
     * @param members the members; Redis refuses an empty list.
     * @return the command, which decodes how many members were new.
     * @since 1.0.0
     */
    public fun add(key: Key, members: List<Value>): Command<Long> = command(
        "SADD",
        Decoders.integer,
        Safety.Idempotent,
    ) {
        key(key)
        values(members)
    }

    /**
     * `SREM`: removes [members].
     *
     * @param key the key.
     * @param members the members; Redis refuses an empty list.
     * @return the command, which decodes how many members were removed.
     * @since 1.0.0
     */
    public fun remove(key: Key, members: List<Value>): Command<Long> =
        command("SREM", Decoders.integer, Safety.Idempotent) {
            key(key)
            values(members)
        }

    /**
     * `SMEMBERS`: every member.
     *
     * @param key the key.
     * @return the command, which decodes the members, empty for a missing key.
     * @since 1.0.0
     */
    public fun members(key: Key): Command<List<Value>> =
        command("SMEMBERS", ValueDecoders.values, Safety.ReadOnly) { key(key) }

    /**
     * `SISMEMBER`: whether [member] is a member.
     *
     * @param key the key.
     * @param member the member.
     * @return the command, which decodes whether it is a member.
     * @since 1.0.0
     */
    public fun isMember(key: Key, member: Value): Command<Boolean> =
        command("SISMEMBER", Decoders.boolean, Safety.ReadOnly) {
            key(key)
            value(member)
        }

    /**
     * `SMISMEMBER`: whether each of [members] is a member.
     *
     * @param key the key.
     * @param members the members; Redis refuses an empty list.
     * @return the command, which decodes one answer per member.
     * @since 1.0.0
     */
    public fun areMembers(key: Key, members: List<Value>): Command<List<Boolean>> =
        command("SMISMEMBER", ValueDecoders.booleans, Safety.ReadOnly) {
            key(key)
            values(members)
        }

    /**
     * `SCARD`: how many members the set has.
     *
     * @param key the key.
     * @return the command, which decodes the count.
     * @since 1.0.0
     */
    public fun size(key: Key): Command<Long> = command("SCARD", Decoders.integer, Safety.ReadOnly) { key(key) }

    /**
     * `SPOP`: removes and answers random members.
     *
     * @param key the key.
     * @param count how many members, zero or more.
     * @return the command, which decodes the members, empty for a missing key.
     * @since 1.0.0
     */
    public fun pop(key: Key, count: Long = 1): Command<List<Value>> = command("SPOP", ValueDecoders.valuesOrNil) {
        key(key)
        number(count)
    }

    /**
     * `SRANDMEMBER`: random members.
     *
     * @param key the key.
     * @param count how many members; a negative count may name a member more than once.
     * @return the command, which decodes the members, empty for a missing key.
     * @since 1.0.0
     */
    public fun random(key: Key, count: Long = 1): Command<List<Value>> =
        command("SRANDMEMBER", ValueDecoders.valuesOrNil, Safety.ReadOnly) {
            key(key)
            number(count)
        }

    /**
     * `SMOVE`: moves [member] from [source] to [target].
     *
     * @param source the key of the set the member leaves.
     * @param target the key of the set the member joins.
     * @param member the member.
     * @return the command, which decodes whether the member was moved.
     * @since 1.0.0
     */
    public fun move(source: Key, target: Key, member: Value): Command<Boolean> = command("SMOVE", Decoders.boolean) {
        key(source)
        key(target)
        value(member)
    }

    /**
     * `SINTER`: the members every set of [keys] has.
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes the members.
     * @since 1.0.0
     */
    public fun intersect(keys: List<Key>): Command<List<Value>> = combined("SINTER", keys)

    /**
     * `SUNION`: the members any set of [keys] has.
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes the members.
     * @since 1.0.0
     */
    public fun union(keys: List<Key>): Command<List<Value>> = combined("SUNION", keys)

    /**
     * `SDIFF`: the members of the first set of [keys] no other set has.
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes the members.
     * @since 1.0.0
     */
    public fun difference(keys: List<Key>): Command<List<Value>> = combined("SDIFF", keys)

    /**
     * `SINTERSTORE`: stores the intersection of [keys] under [target].
     *
     * @param target the key of the result.
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes the size of the result.
     * @since 1.0.0
     */
    public fun intersectInto(target: Key, keys: List<Key>): Command<Long> = stored("SINTERSTORE", target, keys)

    /**
     * `SUNIONSTORE`: stores the union of [keys] under [target].
     *
     * @param target the key of the result.
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes the size of the result.
     * @since 1.0.0
     */
    public fun unionInto(target: Key, keys: List<Key>): Command<Long> = stored("SUNIONSTORE", target, keys)

    /**
     * `SDIFFSTORE`: stores the difference of [keys] under [target].
     *
     * The command is idempotent, and so retried after a lost reply, unless [target] is among the keys after the first:
     * the difference then subtracts its own result when it runs twice, so it is unsafe.
     *
     * @param target the key of the result.
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes the size of the result.
     * @since 1.0.0
     */
    public fun differenceInto(target: Key, keys: List<Key>): Command<Long> {
        val isSubtracted = target in keys.drop(1)
        val safety = Safety.Unsafe.takeIf { isSubtracted } ?: Safety.Idempotent
        return stored(name = "SDIFFSTORE", target = target, keys = keys, safety = safety)
    }

    /**
     * `SINTERCARD`: the size of the intersection of [keys].
     *
     * @param keys the keys; Redis refuses an empty list.
     * @param limit the count at which the server stops counting, or zero for no limit.
     * @return the command, which decodes the size.
     * @since 1.0.0
     */
    public fun intersectionSize(keys: List<Key>, limit: Long = 0): Command<Long> =
        command("SINTERCARD", Decoders.integer, Safety.ReadOnly) {
            number(keys.size.toLong())
            keys(keys)
            token("LIMIT")
            number(limit)
        }

    private fun combined(name: String, keys: List<Key>): Command<List<Value>> =
        command(name, ValueDecoders.values, Safety.ReadOnly) { keys(keys) }

    private fun stored(name: String, target: Key, keys: List<Key>, safety: Safety = Safety.Idempotent): Command<Long> =
        command(name, Decoders.integer, safety) {
            key(target)
            keys(keys)
        }
}
