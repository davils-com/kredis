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

package com.davils.kredis.core.failure

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.report.ValidationReport
import kotlin.time.Duration

private const val HASH_FACTOR: Int = 31
private const val MESSAGE_SEPARATOR: Char = ' '

/**
 * Why a call of a client failed. Every failure carries a [classification], which decides whether the call is tried
 * again, and a constant [message]. No failure carries a key, a value, a payload or a secret; the text of an error of
 * the server and the reason of a broken connection are kept in [diagnostic]s only when the telemetry of the client
 * switched the diagnostics on, and then escaped through `SafeText`.
 *
 * @since 1.0.0
 */
public sealed interface ClientFailure {
    /**
     * Whether trying the call again can succeed.
     *
     * @since 1.0.0
     */
    public val classification: FailureClass

    /**
     * A constant sentence that names the failure without any detail of the call.
     *
     * @since 1.0.0
     */
    public val message: String

    /**
     * The server answered with an error.
     *
     * @property code the code the error starts with.
     * @property diagnostic the escaped text of the error, or `null` unless the diagnostics are on.
     * @property detail the raw text of the error, for the modules of Kredis that read redirects and missing scripts;
     *   it is never shown by `toString`.
     * @since 1.0.0
     */
    public class Server(
        public val code: ErrorCode,
        public val diagnostic: String? = null,
        @property:DavilsInternal public val detail: String = "",
    ) : ClientFailure {
        override val classification: FailureClass get() = code.classification

        override val message: String get() = "The server answered with an error"

        override fun equals(other: Any?): Boolean =
            other is Server && other.code == code && other.diagnostic == diagnostic && other.detail == detail

        override fun hashCode(): Int = listOf(code, diagnostic, detail).hashCode()

        /**
         * Whether the message of the error, its text after the code, starts with [prefix], ignoring case, such as
         * `Function not found` of `ERR Function not found`; for the modules of Kredis that tell errors of one code
         * apart. It reads the raw text, so it answers alike whether or not the diagnostics are on, and it hands the
         * text to nobody.
         *
         * @param prefix the start of the message, without the code.
         * @return whether the message starts with [prefix]; `false` for an error without a message, unless [prefix] is
         *   empty.
         * @since 1.0.0
         */
        @DavilsInternal
        public fun hasMessage(prefix: String): Boolean {
            val message = detail.substringAfter(delimiter = MESSAGE_SEPARATOR, missingDelimiterValue = "")
            return message.startsWith(prefix, ignoreCase = true)
        }

        override fun toString(): String = "Server(code=$code)"
    }

    /**
     * The connection broke or could not be opened.
     *
     * @property phase where the call stood.
     * @property diagnostic the escaped reason, or `null` unless the diagnostics are on.
     * @since 1.0.0
     */
    public class Connection(public val phase: Phase, public val diagnostic: String? = null) : ClientFailure {
        override val classification: FailureClass get() = phase.classification

        override val message: String get() = "The connection to the server failed"

        override fun equals(other: Any?): Boolean =
            other is Connection && other.phase == phase && other.diagnostic == diagnostic

        override fun hashCode(): Int = phase.hashCode() * HASH_FACTOR + diagnostic.hashCode()

        override fun toString(): String = "Connection(phase=$phase)"
    }

    /**
     * A limit of time ran out.
     *
     * @property limit the limit that ran out.
     * @property phase where the call stood.
     * @since 1.0.0
     */
    public class Timeout(public val limit: Duration, public val phase: Phase) : ClientFailure {
        override val classification: FailureClass get() = phase.classification

        override val message: String get() = "A limit of time of the client ran out"

        override fun equals(other: Any?): Boolean = other is Timeout && other.limit == limit && other.phase == phase

        override fun hashCode(): Int = limit.hashCode() * HASH_FACTOR + phase.hashCode()

        override fun toString(): String = "Timeout(limit=$limit, phase=$phase)"
    }

    /**
     * The call was refused before it reached the server.
     *
     * @property kind what refused it.
     * @since 1.0.0
     */
    public class Rejected(public val kind: RejectionKind) : ClientFailure {
        override val classification: FailureClass get() = FailureClass.Transient

        override val message: String get() = "The call was refused before it reached the server"

        override fun equals(other: Any?): Boolean = other is Rejected && other.kind == kind

        override fun hashCode(): Int = kind.hashCode()

        override fun toString(): String = "Rejected(kind=$kind)"
    }

    /**
     * No server could be found to serve the call, such as while a cluster leaves the slot of a key without a node or
     * while no sentinel names a primary; nothing was sent, so trying again is safe and may succeed once the topology
     * changed.
     *
     * @property reason why no server could be found.
     * @since 1.0.0
     */
    public class Unavailable(public val reason: UnavailableReason) : ClientFailure {
        override val classification: FailureClass get() = FailureClass.Transient

        override val message: String get() = "No server could be found to serve the call"

        override fun equals(other: Any?): Boolean = other is Unavailable && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Unavailable(reason=$reason)"
    }

    /**
     * The TLS session could not be established or broke.
     *
     * @property diagnostic the escaped reason, or `null` unless the diagnostics are on.
     * @since 1.0.0
     */
    public class Tls(public val diagnostic: String? = null) : ClientFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The TLS session with the server failed"

        override fun equals(other: Any?): Boolean = other is Tls && other.diagnostic == diagnostic

        override fun hashCode(): Int = diagnostic.hashCode()

        override fun toString(): String = "Tls"
    }

    /**
     * The server broke the protocol or a reply exceeded a limit, so the connection was closed. A command that was
     * written may have run.
     *
     * @property diagnostic the reason, or `null` unless the diagnostics are on.
     * @since 1.0.0
     */
    public class Protocol(public val diagnostic: String? = null) : ClientFailure {
        override val classification: FailureClass get() = FailureClass.Uncertain

        override val message: String get() = "The server broke the protocol or a limit of the client"

        override fun equals(other: Any?): Boolean = other is Protocol && other.diagnostic == diagnostic

        override fun hashCode(): Int = diagnostic.hashCode()

        override fun toString(): String = "Protocol"
    }

    /**
     * The reply of a command has another shape than its decoder expects. The command ran.
     *
     * @property command the name of the command, such as `GET` or `CLIENT LIST`.
     * @property diagnostic the reason, or `null` unless the diagnostics are on.
     * @since 1.0.0
     */
    public class Decode(public val command: String, public val diagnostic: String? = null) : ClientFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The reply of the command could not be decoded"

        override fun equals(other: Any?): Boolean =
            other is Decode && other.command == command && other.diagnostic == diagnostic

        override fun hashCode(): Int = command.hashCode() * HASH_FACTOR + diagnostic.hashCode()

        override fun toString(): String = "Decode(command=$command)"
    }

    /**
     * The call cannot be served.
     *
     * @property reason why.
     * @since 1.0.0
     */
    public class Unsupported(public val reason: UnsupportedReason) : ClientFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The call cannot be served"

        override fun equals(other: Any?): Boolean = other is Unsupported && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Unsupported(reason=$reason)"
    }

    /**
     * The options or the input of the call are invalid; nothing was sent.
     *
     * @property report every violation, each under the path of its property.
     * @since 1.0.0
     */
    public class Invalid(public val report: ValidationReport) : ClientFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The input of the call is invalid"

        override fun equals(other: Any?): Boolean = other is Invalid && other.report.violations == report.violations

        override fun hashCode(): Int = report.violations.hashCode()

        override fun toString(): String = "Invalid(${report.errors.size} errors)"
    }

    /**
     * The client was closed.
     *
     * @since 1.0.0
     */
    public object Closed : ClientFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The client was closed"

        override fun toString(): String = "Closed"
    }
}
