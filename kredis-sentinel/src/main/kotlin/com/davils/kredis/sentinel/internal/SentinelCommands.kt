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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.sentinel.internal

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.Limits
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Fields
import com.davils.kredis.core.reply.Reply

internal object SentinelCommands {
    const val PRIMARY: String = "master"

    val REPLICAS: Set<String> = setOf("slave", "replica")

    private const val SENTINEL: String = "SENTINEL"
    private const val IP: String = "ip"
    private const val PORT: String = "port"
    private const val FLAGS: String = "flags"
    private const val LINK: String = "master-link-status"
    private const val LINKED: String = "ok"
    private const val FLAG_SEPARATOR: Char = ','
    private const val MAX_LISTED: Int = 1_024
    private const val NO_ADDRESS: String = "the sentinel did not answer with a host and a port"
    private const val NO_LIST: String = "the sentinel did not answer with a list of nodes within the limits"
    private const val NO_ROLE: String = "the node did not answer with its role"

    private val failing: Set<String> = setOf("s_down", "o_down", "disconnected")

    val role: Command<String> = command("ROLE", Decoder(::roleOf), Safety.Idempotent)

    fun primaryOf(master: String): Command<ServerAddress?> = command(
        name = SENTINEL,
        decoder = Decoder(::addressOf),
        safety = Safety.ReadOnly,
        subcommand = "GET-MASTER-ADDR-BY-NAME",
    ) { token(master) }

    fun peersOf(master: String): Command<List<ServerAddress>> = command(
        name = SENTINEL,
        decoder = Decoder { reply -> listedOf(reply, Limits.MAX_REPLICAS, ::isAny) },
        safety = Safety.ReadOnly,
        subcommand = "SENTINELS",
    ) { token(master) }

    fun replicasOf(master: String): Command<List<ServerAddress>> = command(
        name = SENTINEL,
        decoder = Decoder { reply -> listedOf(reply, Limits.MAX_REPLICAS, ::isServing) },
        safety = Safety.ReadOnly,
        subcommand = "REPLICAS",
    ) { token(master) }

    private fun addressOf(reply: Reply): DecodeResult<ServerAddress?> {
        if (reply == Reply.Nil) return Decoders.decoded(null)
        val parts = Decoders.itemsOf(reply)?.takeIf { pair -> pair.size == 2 }
        val address = parts?.let { (host, port) -> addressOf(host, port) }
        return address?.let { found -> Decoders.decoded(found) } ?: DecodeResult.Rejected(NO_ADDRESS)
    }

    private fun listedOf(
        reply: Reply,
        limit: Int,
        isKept: (Map<String, Reply>) -> Boolean,
    ): DecodeResult<List<ServerAddress>> {
        val listed = Decoders.itemsOf(reply)?.takeIf { items -> items.size <= MAX_LISTED }
        val fields = listed?.run { mapNotNull(Fields::of).filter(isKept) }
        val addresses = fields?.mapNotNull { found -> addressOf(host = found[IP], port = found[PORT]) }
        return addresses?.let { found -> Decoders.decoded(found.take(limit)) } ?: DecodeResult.Rejected(NO_LIST)
    }

    private fun isAny(fields: Map<String, Reply>): Boolean = fields.isNotEmpty()

    private fun isServing(fields: Map<String, Reply>): Boolean {
        val flags = fields[FLAGS]?.let(Fields::textOf).orEmpty()
        val isFailing = flags.split(FLAG_SEPARATOR).any { flag -> flag in failing }
        val link = fields[LINK]?.let(Fields::textOf)
        return !isFailing && link == LINKED
    }

    private fun addressOf(host: Reply?, port: Reply?): ServerAddress? {
        val name = host?.let(Fields::textOf)?.let(Host::parseOrNull)
        val text = port?.let(Fields::textOf)
        val number = text?.toIntOrNull()?.takeIf { found -> found in 1..Port.MAX.value }
        if (name == null || number == null) return null
        return ServerAddress(name, Port(number))
    }

    private fun roleOf(reply: Reply): DecodeResult<String> {
        val first = Decoders.itemsOf(reply)?.firstOrNull()
        val role = first?.let(Fields::textOf)
        return role?.let { found -> Decoders.decoded(found) } ?: DecodeResult.Rejected(NO_ROLE)
    }
}
