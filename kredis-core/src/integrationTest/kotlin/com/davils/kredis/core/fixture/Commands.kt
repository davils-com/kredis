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

package com.davils.kredis.core.fixture

import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply

internal fun get(key: String): Command<String?> =
    command("GET", Decoders.nullable(Decoders.text), Safety.ReadOnly) { key(Key.of(key)) }

internal fun set(key: String, value: String): Command<Unit> = command("SET", Decoders.ok, Safety.Idempotent) {
    key(Key.of(key))
    value(Value.of(value))
}

internal fun incr(key: String): Command<Long> = command("INCR", Decoders.integer) { key(Key.of(key)) }

internal fun push(key: String, value: String): Command<Long> = command("RPUSH", Decoders.integer) {
    key(Key.of(key))
    value(Value.of(value))
}

internal fun raw(vararg words: String): Command<Reply> = command(words.first(), Decoders.reply) {
    words.drop(1).forEach(::token)
}
