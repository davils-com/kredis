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

package com.davils.kredis.commands.key

import com.davils.kredis.commands.ExpireCondition
import com.davils.kredis.commands.Expiry
import com.davils.kredis.commands.Pattern
import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.condition
import com.davils.kredis.commands.internal.flag
import com.davils.kredis.commands.internal.millisecondsOf
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import kotlin.time.Duration

/**
 * The commands of keys of any type: `DEL`, `EXISTS`, `PEXPIRE`, `TYPE`, `RENAME`, `COPY` and the like. Every function
 * only builds a command; run it through any `Commands`.
 *
 * @since 1.0.0
 */
public object Keys {
    private const val OBJECT: String = "OBJECT"
    private const val REPLACE: String = "REPLACE"

    /**
     * `DEL`: deletes [keys].
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes how many keys were deleted.
     * @since 1.0.0
     */
    public fun delete(keys: List<Key>): Command<Long> =
        command("DEL", Decoders.integer, Safety.Idempotent) { keys(keys) }

    /**
     * `UNLINK`: deletes [keys] and frees their memory in the background.
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes how many keys were deleted.
     * @since 1.0.0
     */
    public fun unlink(keys: List<Key>): Command<Long> =
        command("UNLINK", Decoders.integer, Safety.Idempotent) { keys(keys) }

    /**
     * `EXISTS`: counts the existing keys among [keys]; a key named twice counts twice.
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes the count.
     * @since 1.0.0
     */
    public fun exists(keys: List<Key>): Command<Long> =
        command("EXISTS", Decoders.integer, Safety.ReadOnly) { keys(keys) }

    /**
     * `TOUCH`: updates the last access time of [keys].
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes how many keys exist.
     * @since 1.0.0
     */
    public fun touch(keys: List<Key>): Command<Long> =
        command("TOUCH", Decoders.integer, Safety.Idempotent) { keys(keys) }

    /**
     * `PEXPIRE` or `PEXPIREAT`: lets [key] expire as [expiry] says.
     *
     * @param key the key.
     * @param expiry when the key expires.
     * @param condition whether the expiry replaces the one the key has.
     * @return the command, which decodes whether the expiry was set; `false` for a missing key or a [condition]
     *   that did not hold.
     * @since 1.0.0
     */
    public fun expire(key: Key, expiry: Expiry, condition: ExpireCondition = ExpireCondition.Always): Command<Boolean> {
        val isRelative = expiry is Expiry.In
        val name = "PEXPIRE".takeIf { isRelative } ?: "PEXPIREAT"
        val safety = Safety.Unsafe.takeIf { isRelative } ?: Safety.Idempotent
        return command(name, Decoders.boolean, safety) {
            key(key)
            number(millisecondsOf(expiry))
            condition(condition)
        }
    }

    /**
     * `PERSIST`: removes the time to live of [key].
     *
     * @param key the key.
     * @return the command, which decodes whether a time to live was removed.
     * @since 1.0.0
     */
    public fun persist(key: Key): Command<Boolean> =
        command("PERSIST", Decoders.boolean, Safety.Idempotent) { key(key) }

    /**
     * `PTTL`: how long [key] lives on.
     *
     * @param key the key.
     * @return the command, which decodes the time to live.
     * @since 1.0.0
     */
    public fun timeToLive(key: Key): Command<TimeToLive> =
        command("PTTL", KeyDecoders.timeToLive, Safety.ReadOnly) { key(key) }

    /**
     * `PEXPIRETIME`: when [key] expires.
     *
     * @param key the key.
     * @return the command, which decodes the expire time.
     * @since 1.0.0
     */
    public fun expireTime(key: Key): Command<ExpireTime> =
        command("PEXPIRETIME", KeyDecoders.expireTime, Safety.ReadOnly) { key(key) }

    /**
     * `TYPE`: the type of the value under [key].
     *
     * @param key the key.
     * @return the command, which decodes the type, [KeyType.Other] for a type this module does not know.
     * @since 1.0.0
     */
    public fun type(key: Key): Command<KeyType> = command("TYPE", KeyDecoders.type, Safety.ReadOnly) { key(key) }

    /**
     * `RENAME` or `RENAMENX`: renames [source] to [target].
     *
     * @param source the key to rename; Redis refuses a missing key.
     * @param target the new name.
     * @param isReplacing whether an existing [target] is overwritten.
     * @return the command, which decodes whether the key was renamed; `false` only when [target] exists and
     *   [isReplacing] is `false`.
     * @since 1.0.0
     */
    public fun rename(source: Key, target: Key, isReplacing: Boolean = true): Command<Boolean> {
        if (isReplacing) return command("RENAME", ValueDecoders.okOrNil) { renamed(source, target) }
        return command("RENAMENX", Decoders.boolean) { renamed(source, target) }
    }

    /**
     * `COPY`: copies the value under [source] to [target].
     *
     * @param source the key to copy.
     * @param target the key of the copy.
     * @param database the database of the copy, or `null` for the database of the connection.
     * @param isReplacing whether an existing [target] is overwritten.
     * @return the command, which decodes whether the value was copied.
     * @since 1.0.0
     */
    public fun copy(source: Key, target: Key, database: Int? = null, isReplacing: Boolean = false): Command<Boolean> =
        command("COPY", Decoders.boolean) {
            renamed(source, target)
            database?.let { present ->
                token("DB")
                number(present.toLong())
            }
            flag(REPLACE, isReplacing)
        }

    /**
     * `RANDOMKEY`: a random key of the database.
     *
     * @return the command, which decodes the key or `null` for an empty database.
     * @since 1.0.0
     */
    public fun randomKey(): Command<Key?> = command("RANDOMKEY", ValueDecoders.nullableKey, Safety.ReadOnly)

    /**
     * `KEYS`: every key that matches [pattern]. It walks the whole database at once and blocks the server meanwhile;
     * prefer `Scans.keys` outside of tests.
     *
     * @param pattern the pattern.
     * @return the command, which decodes the keys.
     * @since 1.0.0
     */
    public fun matching(pattern: Pattern): Command<List<Key>> =
        command("KEYS", ValueDecoders.keys, Safety.ReadOnly) { bytes(pattern.bytes) }

    /**
     * `DUMP`: the serialized value under [key].
     *
     * @param key the key.
     * @return the command, which decodes the payload or `null` for a missing key.
     * @since 1.0.0
     */
    public fun dump(key: Key): Command<Value?> = command("DUMP", ValueDecoders.nullableValue, Safety.ReadOnly) {
        key(key)
    }

    /**
     * `RESTORE`: stores a payload of `DUMP` under [key]. The server checks the checksum of the payload, but a
     * payload is trusted to come from a server of the application.
     *
     * @param key the key.
     * @param payload the payload.
     * @param timeToLive the time to live of the key, or zero for none.
     * @param isReplacing whether an existing [key] is overwritten.
     * @return the command.
     * @since 1.0.0
     */
    public fun restore(
        key: Key,
        payload: Value,
        timeToLive: Duration = Duration.ZERO,
        isReplacing: Boolean = false,
    ): Command<Unit> = command("RESTORE", Decoders.ok) {
        key(key)
        number(timeToLive.inWholeMilliseconds)
        value(payload)
        flag(REPLACE, isReplacing)
    }

    /**
     * `OBJECT ENCODING`: how the server stores the value under [key], such as `listpack`.
     *
     * @param key the key.
     * @return the command, which decodes the encoding or `null` for a missing key.
     * @since 1.0.0
     */
    public fun encoding(key: Key): Command<String?> = command(
        name = OBJECT,
        decoder = ValueDecoders.nullableText,
        safety = Safety.ReadOnly,
        subcommand = "ENCODING",
    ) { key(key) }

    /**
     * `OBJECT IDLETIME`: how many seconds [key] has not been accessed.
     *
     * @param key the key.
     * @return the command, which decodes the seconds or `null` for a missing key.
     * @since 1.0.0
     */
    public fun idleTime(key: Key): Command<Long?> = command(
        name = OBJECT,
        decoder = ValueDecoders.nullableInteger,
        safety = Safety.ReadOnly,
        subcommand = "IDLETIME",
    ) { key(key) }

    private fun CommandBuilder.renamed(source: Key, target: Key) {
        key(source)
        key(target)
    }
}
