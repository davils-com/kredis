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

import com.davils.kredis.core.Limits

/**
 * The names of the channels of keyspace notifications, for [PubSub.subscribePatterns]. The server sends them only
 * when `notify-keyspace-events` switches them on. A pattern is a glob of Redis; text from input becomes a pattern
 * that matches only itself through [literal].
 *
 * @since 1.0.0
 */
public object Keyspace {
    private const val ALL: String = "*"
    private const val ESCAPE: Char = '\\'

    private val special: Set<Char> = setOf('*', '?', '[', ']', ESCAPE)

    /**
     * The pattern of the notifications about the keys of [database] that match [keyPattern], such as
     * `__keyspace@0__:user:*`; every message names the event as its payload.
     *
     * @param database the database, from 0 to [Limits.MAX_DATABASE].
     * @param keyPattern the glob of the keys; every key by default.
     * @return the pattern.
     * @throws IllegalArgumentException if [database] is out of its range.
     * @since 1.0.0
     */
    public fun keys(database: Int, keyPattern: String = ALL): String = "__keyspace@${checked(database)}__:$keyPattern"

    /**
     * The pattern of the notifications about the events of [database] that match [eventPattern], such as
     * `__keyevent@0__:expired`; every message names the key as its payload.
     *
     * @param database the database, from 0 to [Limits.MAX_DATABASE].
     * @param eventPattern the glob of the events; every event by default.
     * @return the pattern.
     * @throws IllegalArgumentException if [database] is out of its range.
     * @since 1.0.0
     */
    public fun events(database: Int, eventPattern: String = ALL): String =
        "__keyevent@${checked(database)}__:$eventPattern"

    /**
     * [text] with every special character of a glob of Redis escaped, so that it matches only itself, such as a key
     * that comes from input in [keys].
     *
     * @param text the text.
     * @return the escaped text.
     * @since 1.0.0
     */
    public fun literal(text: String): String = buildString(text.length) {
        text.forEach { character ->
            if (character in special) append(ESCAPE)
            append(character)
        }
    }

    private fun checked(database: Int): Int {
        require(database in 0..Limits.MAX_DATABASE) { "A database must be between 0 and ${Limits.MAX_DATABASE}" }
        return database
    }
}
