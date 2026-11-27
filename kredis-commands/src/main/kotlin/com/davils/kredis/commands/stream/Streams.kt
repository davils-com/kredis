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

package com.davils.kredis.commands.stream

import com.davils.kredis.commands.internal.Timeouts
import com.davils.kredis.commands.internal.counted
import com.davils.kredis.commands.internal.flag
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import kotlin.time.Duration

/**
 * The commands of streams: `XADD`, `XRANGE`, `XREAD`, the consumer groups with `XREADGROUP`, `XACK`, `XPENDING`,
 * `XCLAIM` and `XAUTOCLAIM`, and the like. Every function only builds a command; run a plain one through any
 * `Commands` and a blocking one through `BlockingCommands`, which only an exclusive scope offers. The names of groups
 * and consumers travel as one argument each.
 *
 * A blocking read waits at most its timeout: [Duration.INFINITE] and zero wait without limit, as Redis reads zero,
 * a positive timeout below one millisecond waits one millisecond and a negative timeout is refused by the server.
 *
 * @since 1.0.0
 */
public object Streams {
    private const val GROUP: String = "XGROUP"
    private const val READ: String = "XREAD"
    private const val READ_GROUP: String = "XREADGROUP"
    private const val PENDING: String = "XPENDING"

    /**
     * `XADD`: appends an entry of [fields] to the stream under [key].
     *
     * @param key the key.
     * @param fields the fields and their values; Redis refuses an empty map.
     * @param id the id of the entry, [StreamId.AUTO] to let the server choose it.
     * @param trim how the stream is trimmed along with the append, or `null` to keep every entry.
     * @param isCreating whether a missing stream is created; without it, `NOMKSTREAM` leaves it missing.
     * @return the command, which decodes the id of the entry or `null` when the stream was missing and not created.
     * @since 1.0.0
     */
    public fun add(
        key: Key,
        fields: Map<Value, Value>,
        id: StreamId = StreamId.AUTO,
        trim: StreamTrim? = null,
        isCreating: Boolean = true,
    ): Command<StreamId?> = command("XADD", StreamDecoders.nullableId) {
        key(key)
        flag("NOMKSTREAM", !isCreating)
        trim?.let { present -> trimmed(present) }
        id(id)
        fields.forEach { (field, value) ->
            value(field)
            value(value)
        }
    }

    /**
     * `XRANGE`: the entries from [start] to [end], both included.
     *
     * @param key the key.
     * @param start the lowest id.
     * @param end the highest id.
     * @param count how many entries at most, or `null` for all.
     * @return the command, which decodes the entries.
     * @since 1.0.0
     */
    public fun range(
        key: Key,
        start: StreamId = StreamId.MIN,
        end: StreamId = StreamId.MAX,
        count: Long? = null,
    ): Command<List<StreamEntry>> = ranged(name = "XRANGE", key = key, first = start, second = end, count = count)

    /**
     * `XREVRANGE`: the entries from [end] down to [start], both included.
     *
     * @param key the key.
     * @param end the highest id.
     * @param start the lowest id.
     * @param count how many entries at most, or `null` for all.
     * @return the command, which decodes the entries, the newest first.
     * @since 1.0.0
     */
    public fun reverseRange(
        key: Key,
        end: StreamId = StreamId.MAX,
        start: StreamId = StreamId.MIN,
        count: Long? = null,
    ): Command<List<StreamEntry>> = ranged(name = "XREVRANGE", key = key, first = end, second = start, count = count)

    /**
     * `XLEN`: how many entries the stream has.
     *
     * @param key the key.
     * @return the command, which decodes the count.
     * @since 1.0.0
     */
    public fun length(key: Key): Command<Long> = command("XLEN", Decoders.integer, Safety.ReadOnly) { key(key) }

    /**
     * `XDEL`: deletes the entries of [ids].
     *
     * @param key the key.
     * @param ids the ids; Redis refuses an empty list.
     * @return the command, which decodes how many entries were deleted.
     * @since 1.0.0
     */
    public fun delete(key: Key, ids: List<StreamId>): Command<Long> =
        command("XDEL", Decoders.integer, Safety.Idempotent) {
            key(key)
            ids(ids)
        }

    /**
     * `XTRIM`: trims the stream as [trim] says.
     *
     * @param key the key.
     * @param trim how the stream is trimmed.
     * @return the command, which decodes how many entries were removed.
     * @since 1.0.0
     */
    public fun trim(key: Key, trim: StreamTrim): Command<Long> = command("XTRIM", Decoders.integer, Safety.Idempotent) {
        key(key)
        trimmed(trim)
    }

    /**
     * `XREAD`: the entries of [streams] after the given ids, without waiting.
     *
     * @param streams the keys of the streams and the id after which each is read; Redis refuses an empty map.
     * @param count how many entries per stream at most, or `null` for all.
     * @return the command, which decodes the entries of every stream that has some, from RESP2 and RESP3 alike.
     * @since 1.0.0
     */
    public fun read(streams: Map<Key, StreamId>, count: Long? = null): Command<List<StreamMessages>> =
        command(READ, StreamDecoders.messages, Safety.ReadOnly) {
            count?.let { present -> counted(present) }
            streams(streams)
        }

    /**
     * `XREAD … BLOCK`: waits until one of [streams] has entries after the given ids, then answers them.
     *
     * @param streams the keys of the streams and the id after which each is read; Redis refuses an empty map.
     * @param timeout how long the server waits at most.
     * @param count how many entries per stream at most, or `null` for all.
     * @return the command, which decodes the entries, empty when the timeout ran out.
     * @since 1.0.0
     */
    public fun blockingRead(
        streams: Map<Key, StreamId>,
        timeout: Duration,
        count: Long? = null,
    ): BlockingCommand<List<StreamMessages>> {
        val read = command(READ, StreamDecoders.messages, Safety.ReadOnly) {
            count?.let { present -> counted(present) }
            blocking(timeout)
            streams(streams)
        }
        return Timeouts.blocking(read, timeout)
    }

    /**
     * `XREADGROUP`: reads [streams] as [consumer] of [group], without waiting.
     *
     * @param group the name of the consumer group.
     * @param consumer the name of the consumer, created on first use.
     * @param streams the keys of the streams and the id after which each is read, [StreamId.UNDELIVERED] for new
     *   entries; Redis refuses an empty map.
     * @param count how many entries per stream at most, or `null` for all.
     * @param isAcknowledgedOnRead whether the entries count as acknowledged at once instead of joining the pending
     *   list, as `NOACK` does.
     * @return the command, which decodes the entries.
     * @since 1.0.0
     */
    public fun readGroup(
        group: String,
        consumer: String,
        streams: Map<Key, StreamId>,
        count: Long? = null,
        isAcknowledgedOnRead: Boolean = false,
    ): Command<List<StreamMessages>> = command(READ_GROUP, StreamDecoders.messages) {
        grouped(group = group, consumer = consumer, count = count, isAcknowledgedOnRead = isAcknowledgedOnRead)
        streams(streams)
    }

    /**
     * `XREADGROUP … BLOCK`: waits until one of [streams] has entries for [consumer] of [group], then answers them.
     *
     * @param group the name of the consumer group.
     * @param consumer the name of the consumer, created on first use.
     * @param streams the keys of the streams and the id after which each is read, [StreamId.UNDELIVERED] for new
     *   entries; Redis refuses an empty map.
     * @param timeout how long the server waits at most.
     * @param count how many entries per stream at most, or `null` for all.
     * @param isAcknowledgedOnRead whether the entries count as acknowledged at once instead of joining the pending
     *   list, as `NOACK` does.
     * @return the command, which decodes the entries, empty when the timeout ran out.
     * @since 1.0.0
     */
    public fun blockingReadGroup(
        group: String,
        consumer: String,
        streams: Map<Key, StreamId>,
        timeout: Duration,
        count: Long? = null,
        isAcknowledgedOnRead: Boolean = false,
    ): BlockingCommand<List<StreamMessages>> {
        val read = command(READ_GROUP, StreamDecoders.messages) {
            grouped(group = group, consumer = consumer, count = count, isAcknowledgedOnRead = isAcknowledgedOnRead)
            blocking(timeout)
            streams(streams)
        }
        return Timeouts.blocking(read, timeout)
    }

    /**
     * `XGROUP CREATE`: creates [group] on the stream under [key].
     *
     * @param key the key.
     * @param group the name of the group; Redis refuses a name the stream already has.
     * @param id the id after which the group starts reading, [StreamId.LATEST] for new entries only.
     * @param isCreatingStream whether a missing stream is created, as `MKSTREAM` does.
     * @return the command.
     * @since 1.0.0
     */
    public fun createGroup(
        key: Key,
        group: String,
        id: StreamId = StreamId.LATEST,
        isCreatingStream: Boolean = false,
    ): Command<Unit> = command(GROUP, Decoders.ok, subcommand = "CREATE") {
        key(key)
        token(group)
        id(id)
        flag("MKSTREAM", isCreatingStream)
    }

    /**
     * `XGROUP DESTROY`: deletes [group] and its pending list.
     *
     * @param key the key.
     * @param group the name of the group.
     * @return the command, which decodes whether the group existed.
     * @since 1.0.0
     */
    public fun destroyGroup(key: Key, group: String): Command<Boolean> = command(
        name = GROUP,
        decoder = Decoders.boolean,
        safety = Safety.Idempotent,
        subcommand = "DESTROY",
    ) {
        key(key)
        token(group)
    }

    /**
     * `XGROUP SETID`: moves the last delivered id of [group] to [id].
     *
     * @param key the key.
     * @param group the name of the group.
     * @param id the new last delivered id.
     * @return the command.
     * @since 1.0.0
     */
    public fun setGroupId(key: Key, group: String, id: StreamId): Command<Unit> = command(
        name = GROUP,
        decoder = Decoders.ok,
        safety = Safety.Idempotent,
        subcommand = "SETID",
    ) {
        key(key)
        token(group)
        id(id)
    }

    /**
     * `XGROUP CREATECONSUMER`: creates [consumer] in [group].
     *
     * @param key the key.
     * @param group the name of the group.
     * @param consumer the name of the consumer.
     * @return the command, which decodes whether the consumer was new.
     * @since 1.0.0
     */
    public fun createConsumer(key: Key, group: String, consumer: String): Command<Boolean> = command(
        name = GROUP,
        decoder = Decoders.boolean,
        safety = Safety.Idempotent,
        subcommand = "CREATECONSUMER",
    ) { consumed(key = key, group = group, consumer = consumer) }

    /**
     * `XGROUP DELCONSUMER`: deletes [consumer] from [group]; its pending entries are lost.
     *
     * @param key the key.
     * @param group the name of the group.
     * @param consumer the name of the consumer.
     * @return the command, which decodes how many pending entries the consumer held.
     * @since 1.0.0
     */
    public fun deleteConsumer(key: Key, group: String, consumer: String): Command<Long> = command(
        name = GROUP,
        decoder = Decoders.integer,
        safety = Safety.Idempotent,
        subcommand = "DELCONSUMER",
    ) { consumed(key = key, group = group, consumer = consumer) }

    /**
     * `XACK`: acknowledges the entries of [ids] for [group].
     *
     * @param key the key.
     * @param group the name of the group.
     * @param ids the ids; Redis refuses an empty list.
     * @return the command, which decodes how many entries were pending and are now acknowledged.
     * @since 1.0.0
     */
    public fun acknowledge(key: Key, group: String, ids: List<StreamId>): Command<Long> =
        command("XACK", Decoders.integer, Safety.Idempotent) {
            key(key)
            token(group)
            ids(ids)
        }

    /**
     * `XPENDING`: the summary of the pending entries of [group].
     *
     * @param key the key.
     * @param group the name of the group.
     * @return the command, which decodes the summary.
     * @since 1.0.0
     */
    public fun pending(key: Key, group: String): Command<PendingSummary> =
        command(PENDING, StreamDecoders.summary, Safety.ReadOnly) {
            key(key)
            token(group)
        }

    /**
     * `XPENDING` with a range: the pending entries of [group] from [start] to [end].
     *
     * @param key the key.
     * @param group the name of the group.
     * @param count how many entries at most.
     * @param start the lowest id.
     * @param end the highest id.
     * @param consumer the consumer whose entries are listed, or `null` for every consumer.
     * @param minIdle how long an entry must have been idle at least, or `null` for any.
     * @return the command, which decodes the entries.
     * @since 1.0.0
     */
    public fun pendingEntries(
        key: Key,
        group: String,
        count: Long,
        start: StreamId = StreamId.MIN,
        end: StreamId = StreamId.MAX,
        consumer: String? = null,
        minIdle: Duration? = null,
    ): Command<List<PendingEntry>> = command(PENDING, StreamDecoders.pending, Safety.ReadOnly) {
        key(key)
        token(group)
        minIdle?.let { present ->
            token("IDLE")
            number(present.inWholeMilliseconds)
        }
        id(start)
        id(end)
        number(count)
        consumer?.let { present -> token(present) }
    }

    /**
     * `XCLAIM`: gives the pending entries of [ids] that were idle at least [minIdle] to [consumer].
     *
     * @param key the key.
     * @param group the name of the group.
     * @param consumer the consumer that takes them over.
     * @param minIdle how long an entry must have been idle at least.
     * @param ids the ids; Redis refuses an empty list.
     * @return the command, which decodes the claimed entries.
     * @since 1.0.0
     */
    public fun claim(
        key: Key,
        group: String,
        consumer: String,
        minIdle: Duration,
        ids: List<StreamId>,
    ): Command<List<StreamEntry>> = command("XCLAIM", StreamDecoders.entries) {
        consumed(key = key, group = group, consumer = consumer)
        number(minIdle.inWholeMilliseconds)
        ids(ids)
    }

    /**
     * `XAUTOCLAIM`: gives the pending entries from [start] on that were idle at least [minIdle] to [consumer].
     *
     * @param key the key.
     * @param group the name of the group.
     * @param consumer the consumer that takes them over.
     * @param minIdle how long an entry must have been idle at least.
     * @param start the id the walk of the pending list starts at.
     * @param count how many entries at most, or `null` for the default of the server.
     * @return the command, which decodes what was claimed and where to continue.
     * @since 1.0.0
     */
    public fun autoClaim(
        key: Key,
        group: String,
        consumer: String,
        minIdle: Duration,
        start: StreamId = StreamId.ZERO,
        count: Long? = null,
    ): Command<AutoClaim> = command("XAUTOCLAIM", StreamDecoders.autoClaim) {
        consumed(key = key, group = group, consumer = consumer)
        number(minIdle.inWholeMilliseconds)
        id(start)
        count?.let { present -> counted(present) }
    }

    /**
     * `XINFO GROUPS`: the consumer groups of the stream.
     *
     * @param key the key.
     * @return the command, which decodes the groups.
     * @since 1.0.0
     */
    public fun groups(key: Key): Command<List<StreamGroup>> = command(
        name = "XINFO",
        decoder = StreamDecoders.groups,
        safety = Safety.ReadOnly,
        subcommand = "GROUPS",
    ) { key(key) }

    private fun ranged(
        name: String,
        key: Key,
        first: StreamId,
        second: StreamId,
        count: Long?,
    ): Command<List<StreamEntry>> = command(name, StreamDecoders.entries, Safety.ReadOnly) {
        key(key)
        id(first)
        id(second)
        count?.let { present -> counted(present) }
    }

    private fun CommandBuilder.grouped(group: String, consumer: String, count: Long?, isAcknowledgedOnRead: Boolean) {
        token("GROUP")
        token(group)
        token(consumer)
        count?.let { present -> counted(present) }
        flag("NOACK", isAcknowledgedOnRead)
    }

    private fun CommandBuilder.consumed(key: Key, group: String, consumer: String) {
        key(key)
        token(group)
        token(consumer)
    }
}
