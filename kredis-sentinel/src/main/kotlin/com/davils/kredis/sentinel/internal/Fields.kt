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

package com.davils.kredis.sentinel.internal

import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlinx.io.bytestring.decodeToString

internal object Fields {
    fun of(reply: Reply): Map<String, Reply>? {
        val entries = Decoders.entriesOf(reply) ?: return null
        val named = entries.mapNotNull { entry -> textOf(entry.key)?.let { name -> name to entry.value } }
        return named.toMap().takeIf { named.size == entries.size }
    }

    fun textOf(reply: Reply): String? {
        val bulk = (reply as? Reply.Bulk)?.run { value.decodeToString() }
        return bulk ?: (reply as? Reply.Status)?.text ?: (reply as? Reply.Verbatim)?.text
    }

    fun integerOf(reply: Reply): Long? = (reply as? Reply.Integer)?.value

    fun itemsOf(reply: Reply): List<Reply>? = Decoders.itemsOf(reply)
}
