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

package com.davils.kredis.commands.fixture

import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import kotlinx.io.bytestring.encodeToByteString

internal val OK: Reply = Reply.Status("OK")

internal val NIL: Reply = Reply.Nil

internal fun bulk(text: String): Reply = Reply.Bulk(text.encodeToByteString())

internal fun integer(value: Long): Reply = Reply.Integer(value)

internal fun decimal(value: Double): Reply = Reply.Decimal(value)

internal fun status(text: String): Reply = Reply.Status(text)

internal fun elements(vararg replies: Reply): Reply = Reply.Elements(replies.toList())

internal fun entries(vararg pairs: Pair<Reply, Reply>): Reply =
    Reply.Entries(pairs.map { (key, value) -> ReplyEntry(key = key, value = value) })
