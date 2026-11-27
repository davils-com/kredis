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

import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import kotlinx.io.bytestring.encodeToByteString

/**
 * The commands that publish messages and inspect the Pub/Sub of the server. They run on any client, transaction or
 * exclusive scope, not on a subscriber connection. Publishing is [Safety.Unsafe]: a message that may have reached the
 * server is never published twice. Channels, patterns and payloads travel as arguments of their own.
 *
 * @since 1.0.0
 */
public object Publishing {
    private const val PUBSUB: String = "PUBSUB"

    private val key: Decoder<Key> = Decoders.mapped(Decoders.bytes, ::Key)

    private val counts: Decoder<Map<Key, Long>> = Decoders.map(key, Decoders.integer)

    /**
     * Publishes [payload] to [channel].
     *
     * @param channel the channel.
     * @param payload the payload.
     * @return the command, which answers how many subscribers received the message.
     * @since 1.0.0
     */
    public fun publish(channel: Key, payload: Value): Command<Long> = command("PUBLISH", Decoders.integer) {
        bytes(channel.bytes)
        value(payload)
    }

    /**
     * Publishes [payload] to the shard channel [channel], which a cluster routes by its slot like a key.
     *
     * @param channel the shard channel.
     * @param payload the payload.
     * @return the command, which answers how many subscribers received the message.
     * @since 1.0.0
     */
    public fun publishShard(channel: Key, payload: Value): Command<Long> = command("SPUBLISH", Decoders.integer) {
        key(channel)
        value(payload)
    }

    /**
     * Lists the channels that have subscribers, all of them or those that match [pattern].
     *
     * @param pattern a glob of channels, or `null` for every channel; escape text from input through
     *   [Keyspace.literal].
     * @return the command.
     * @since 1.0.0
     */
    public fun channels(pattern: String? = null): Command<List<Key>> = listed("CHANNELS", pattern)

    /**
     * Lists the shard channels that have subscribers, all of them or those that match [pattern].
     *
     * @param pattern a glob of shard channels, or `null` for every one.
     * @return the command.
     * @since 1.0.0
     */
    public fun shardChannels(pattern: String? = null): Command<List<Key>> = listed("SHARDCHANNELS", pattern)

    /**
     * Counts the subscribers of [channels], patterns not included.
     *
     * @param channels the channels.
     * @return the command, which answers the count per channel.
     * @since 1.0.0
     */
    public fun subscribers(channels: List<Key>): Command<Map<Key, Long>> = counted("NUMSUB", channels)

    /**
     * Counts the subscribers of the shard channels [channels].
     *
     * @param channels the shard channels.
     * @return the command, which answers the count per shard channel.
     * @since 1.0.0
     */
    public fun shardSubscribers(channels: List<Key>): Command<Map<Key, Long>> = counted("SHARDNUMSUB", channels)

    /**
     * Counts the patterns subscribed by all clients.
     *
     * @return the command.
     * @since 1.0.0
     */
    public fun patterns(): Command<Long> = command(
        name = PUBSUB,
        decoder = Decoders.integer,
        safety = Safety.ReadOnly,
        subcommand = "NUMPAT",
    )

    private fun listed(subcommand: String, pattern: String?): Command<List<Key>> = command(
        name = PUBSUB,
        decoder = Decoders.list(key),
        safety = Safety.ReadOnly,
        subcommand = subcommand,
    ) {
        pattern?.let { present -> bytes(present.encodeToByteString()) }
    }

    private fun counted(subcommand: String, channels: List<Key>): Command<Map<Key, Long>> = command(
        name = PUBSUB,
        decoder = counts,
        safety = Safety.ReadOnly,
        subcommand = subcommand,
    ) {
        channels.forEach { channel -> bytes(channel.bytes) }
    }
}
