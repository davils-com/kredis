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

package com.davils.kredis.core.internal.connection

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.ServerInfo
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.credentials.Credentials
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.internal.execution.Replies
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.protocol.Word
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.tracking.TrackingMode
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.bytestring.encodeToByteString

internal class Handshake(private val configuration: ClientConfiguration, private val diagnostics: Diagnostics) {
    private val clientName: String = configuration.connection.clientName ?: configuration.name

    suspend fun perform(connection: Connection, isTracked: Boolean): HandshakeResult =
        when (val fetched = credentials()) {
            is Outcome.Success -> greeted(connection, fetched.value, isTracked)
            is Outcome.Failure -> HandshakeResult.Failed(fetched.failure)
        }

    private suspend fun greeted(
        connection: Connection,
        credentials: Credentials?,
        isTracked: Boolean,
    ): HandshakeResult {
        val greeted = greet(connection, credentials)
        if (greeted !is HandshakeResult.Ready) return greeted
        val failure = describe(connection) ?: select(connection) ?: tracked(connection, isTracked) ?: setUp(connection)
        return failure?.let(HandshakeResult::Failed) ?: greeted
    }

    suspend fun reauthenticate(connection: Connection): ClientFailure? {
        val credentials = when (val fetched = credentials()) {
            is Outcome.Success -> fetched.value
            is Outcome.Failure -> return fetched.failure
        }
        return credentials?.let { found -> authenticate(connection, found) }
    }

    private suspend fun credentials(): Outcome<Credentials?, ClientFailure> {
        val provider = configuration.credentials ?: return Outcome.Success(null)
        val fetched = attempted { provider.credentials() }
        return fetched.fold(
            onSuccess = { credentials -> Outcome.Success(credentials) },
            onFailure = { thrown ->
                Outcome.Failure(
                    ClientFailure.Connection(Phase.Handshake, diagnostics.of(thrown.toString())),
                )
            },
        )
    }

    private suspend fun greet(connection: Connection, credentials: Credentials?): HandshakeResult {
        if (configuration.protocol == Protocol.Resp2) return legacy(connection, credentials)
        return when (val result = connection.single(helloOf(credentials))) {
            is Outcome.Success -> answered(connection, credentials, result.value)
            is Outcome.Failure -> HandshakeResult.Failed(result.failure)
        }
    }

    private suspend fun answered(connection: Connection, credentials: Credentials?, reply: Reply): HandshakeResult {
        val error = reply as? Reply.Error ?: return HandshakeResult.Ready(infoOf(reply))
        return HandshakeResult.Failed(serverFailureOf(error)).takeUnless { isUnknownHello(error) }
            ?: legacy(connection, credentials)
    }

    private suspend fun legacy(connection: Connection, credentials: Credentials?): HandshakeResult {
        val failure = credentials?.let { found -> authenticate(connection, found) }
            ?: checked(connection, Frame.of(CLIENT, SETNAME, clientName))
        if (failure != null) return HandshakeResult.Failed(failure)
        val info = ServerInfo(
            version = ServerInfo.UNKNOWN,
            mode = ServerInfo.UNKNOWN,
            role = ServerInfo.UNKNOWN,
            protocol = Protocol.Resp2,
        )
        return HandshakeResult.Ready(info)
    }

    private suspend fun authenticate(connection: Connection, credentials: Credentials): ClientFailure? {
        val words = listOf(plain(AUTH)) + credentialWordsOf(credentials)
        return checked(connection, Frame(words))
    }

    private suspend fun describe(connection: Connection): ClientFailure? {
        val result = connection.single(Frame.of(CLIENT, SETINFO, LIBRARY_NAME, LIBRARY))
        return (result as? Outcome.Failure)?.failure
    }

    private suspend fun select(connection: Connection): ClientFailure? {
        val database = configuration.endpoint.database
        if (database == 0) return null
        return checked(connection, Frame.of(SELECT, database.toString()))
    }

    private suspend fun tracked(connection: Connection, isTracked: Boolean): ClientFailure? {
        val tracking = configuration.tracking
        if (!isTracked) return null
        val words = buildList {
            addAll(listOf(CLIENT, TRACKING, ON).map(::plain))
            if (tracking.mode == TrackingMode.Broadcast) add(plain(BROADCAST))
            tracking.prefixes.forEach { prefix ->
                add(plain(PREFIX))
                add(Word.Plain(prefix))
            }
            if (tracking.isNoLoop) add(plain(NO_LOOP))
        }
        return checked(connection, Frame(words))
    }

    private suspend fun setUp(connection: Connection): ClientFailure? =
        configuration.setupCommands.firstNotNullOfOrNull { command -> setUp(connection, command) }

    private suspend fun setUp(connection: Connection, command: Command<*>): ClientFailure? {
        val reply = connection.single(Frame.of(command))
        return Replies.decoded(command, reply, diagnostics).failureOrNull()
    }

    private suspend fun checked(connection: Connection, frame: Frame): ClientFailure? =
        when (val result = connection.single(frame)) {
            is Outcome.Success -> (result.value as? Reply.Error)?.let(::serverFailureOf)
            is Outcome.Failure -> result.failure
        }

    private fun serverFailureOf(error: Reply.Error): ClientFailure =
        ClientFailure.Server(code = error.code, diagnostic = diagnostics.of(error.text), detail = error.text)

    private fun helloOf(credentials: Credentials?): Frame {
        val words = buildList {
            add(plain(HELLO))
            add(plain(Protocol.Resp3.version.toString()))
            if (credentials != null) {
                add(plain(AUTH))
                addAll(credentialWordsOf(credentials))
            }
            add(plain(SETNAME))
            add(plain(clientName))
        }
        return Frame(words)
    }

    private fun credentialWordsOf(credentials: Credentials): List<Word> =
        listOf(plain(credentials.username ?: DEFAULT_USER), Word.Secret(credentials.password))

    private fun infoOf(reply: Reply): ServerInfo {
        val entries = Decoders.entriesOf(reply).orEmpty()
        val fields = entries.associate { entry -> textOf(entry.key) to textOf(entry.value) }
        return ServerInfo(
            version = fields[VERSION] ?: ServerInfo.UNKNOWN,
            mode = fields[MODE] ?: ServerInfo.UNKNOWN,
            role = fields[ROLE] ?: ServerInfo.UNKNOWN,
            protocol = Protocol.Resp3,
        )
    }

    private fun textOf(reply: Reply): String? {
        val bytes = (reply as? Reply.Bulk)?.value
        val bulk = bytes?.takeIf { found -> found.size <= ServerInfo.MAX_FIELD_LENGTH }?.decodeToString()
        val text = bulk ?: (reply as? Reply.Status)?.text
        return text?.takeIf { found -> found.length <= ServerInfo.MAX_FIELD_LENGTH }
    }

    private fun isUnknownHello(reply: Reply.Error): Boolean {
        if (reply.code == ErrorCode.NoProtocol) return true
        return reply.code == ErrorCode.Generic && reply.text.contains(UNKNOWN_COMMAND, ignoreCase = true)
    }

    private fun plain(word: String): Word = Word.Plain(word.encodeToByteString())

    private companion object {
        private const val HELLO: String = "HELLO"
        private const val AUTH: String = "AUTH"
        private const val SETNAME: String = "SETNAME"
        private const val CLIENT: String = "CLIENT"
        private const val SETINFO: String = "SETINFO"
        private const val SELECT: String = "SELECT"
        private const val TRACKING: String = "TRACKING"
        private const val ON: String = "ON"
        private const val BROADCAST: String = "BCAST"
        private const val PREFIX: String = "PREFIX"
        private const val NO_LOOP: String = "NOLOOP"
        private const val LIBRARY_NAME: String = "LIB-NAME"
        private const val LIBRARY: String = "kredis"
        private const val DEFAULT_USER: String = "default"
        private const val UNKNOWN_COMMAND: String = "unknown command"
        private const val VERSION: String = "version"
        private const val MODE: String = "mode"
        private const val ROLE: String = "role"
    }
}
