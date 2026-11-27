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

package com.davils.kredis.core.reply

import com.davils.kore.core.annotation.DavilsInternal
import kotlinx.io.bytestring.decodeToString

/**
 * Reads the fields of replies that describe something by name, such as a node of `CLUSTER SHARDS` or a server a
 * sentinel lists, for the modules of Kredis. A map and an array of alternating names and values are read alike.
 *
 * @since 1.0.0
 */
@DavilsInternal
public object Fields {
    /**
     * The fields of a map, or of an array of alternating names and values, by name.
     *
     * @param reply the reply.
     * @return the fields, or `null` for any other reply, for an array of odd size and when a name is no text; of a
     *   name given twice, the last value counts.
     * @since 1.0.0
     */
    public fun of(reply: Reply): Map<String, Reply>? {
        val entries = Decoders.entriesOf(reply) ?: return null
        val named = entries.mapNotNull { entry -> textOf(entry.key)?.let { name -> name to entry.value } }
        return named.toMap().takeIf { named.size == entries.size }
    }

    /**
     * The text of a bulk string, a status or a verbatim string.
     *
     * @param reply the reply.
     * @return the text, or `null` for any other reply.
     * @since 1.0.0
     */
    public fun textOf(reply: Reply): String? {
        val bulk = (reply as? Reply.Bulk)?.run { value.decodeToString() }
        return bulk ?: (reply as? Reply.Status)?.text ?: (reply as? Reply.Verbatim)?.text
    }

    /**
     * The value of an integer.
     *
     * @param reply the reply.
     * @return the value, or `null` for any other reply.
     * @since 1.0.0
     */
    public fun integerOf(reply: Reply): Long? = (reply as? Reply.Integer)?.value
}
