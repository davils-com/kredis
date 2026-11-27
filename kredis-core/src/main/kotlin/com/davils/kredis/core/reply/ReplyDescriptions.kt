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

internal object ReplyDescriptions {
    fun describe(reply: Reply): String = when (reply) {
        is Reply.Status -> "a status"
        is Reply.Error -> "an error"
        is Reply.Integer -> "an integer"
        is Reply.Bulk -> "a bulk string of ${reply.value.size} bytes"
        is Reply.Verbatim -> "a verbatim string"
        Reply.Nil -> "nil"
        is Reply.Bool -> "a boolean"
        is Reply.Decimal -> "a double"
        is Reply.BigNumber -> "a big number"
        is Reply.Elements -> "an array of ${reply.items.size} elements"
        is Reply.Members -> "a set of ${reply.items.size} members"
        is Reply.Entries -> "a map of ${reply.items.size} entries"
        is Reply.Push -> "a push of ${reply.elements.size} elements"
    }
}
