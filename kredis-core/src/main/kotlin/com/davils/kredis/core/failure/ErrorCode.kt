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

package com.davils.kredis.core.failure

/**
 * The code an error reply of Redis starts with, and what it means for the command.
 *
 * @property prefix the word the error reply starts with.
 * @property classification whether trying the command again can succeed.
 * @since 1.0.0
 */
public enum class ErrorCode(public val prefix: String, public val classification: FailureClass) {
    /**
     * A generic error, such as a wrong number of arguments or an unknown command.
     *
     * @since 1.0.0
     */
    Generic("ERR", FailureClass.Permanent),

    /**
     * The key holds a value of another type.
     *
     * @since 1.0.0
     */
    WrongType("WRONGTYPE", FailureClass.Permanent),

    /**
     * The connection has not authenticated.
     *
     * @since 1.0.0
     */
    NoAuthentication("NOAUTH", FailureClass.Permanent),

    /**
     * The user name or the password is wrong, or the user is disabled.
     *
     * @since 1.0.0
     */
    WrongPassword("WRONGPASS", FailureClass.Permanent),

    /**
     * The ACL of the user does not permit the command, the key or the channel.
     *
     * @since 1.0.0
     */
    NoPermission("NOPERM", FailureClass.Permanent),

    /**
     * The server does not speak the protocol version `HELLO` asked for.
     *
     * @since 1.0.0
     */
    NoProtocol("NOPROTO", FailureClass.Permanent),

    /**
     * A script or a function is running and blocks the server.
     *
     * @since 1.0.0
     */
    Busy("BUSY", FailureClass.Transient),

    /**
     * The consumer group exists already.
     *
     * @since 1.0.0
     */
    BusyGroup("BUSYGROUP", FailureClass.Permanent),

    /**
     * The consumer group or the stream does not exist.
     *
     * @since 1.0.0
     */
    NoGroup("NOGROUP", FailureClass.Permanent),

    /**
     * The server is still loading its data set.
     *
     * @since 1.0.0
     */
    Loading("LOADING", FailureClass.Transient),

    /**
     * The server is a replica and refuses writes.
     *
     * @since 1.0.0
     */
    ReadOnly("READONLY", FailureClass.Transient),

    /**
     * The replica lost its link to the primary and refuses to serve stale data.
     *
     * @since 1.0.0
     */
    MasterDown("MASTERDOWN", FailureClass.Transient),

    /**
     * Too few replicas acknowledge writes for the server to accept one.
     *
     * @since 1.0.0
     */
    NoReplicas("NOREPLICAS", FailureClass.Transient),

    /**
     * The server cannot persist its data and refuses writes.
     *
     * @since 1.0.0
     */
    Misconfigured("MISCONF", FailureClass.Transient),

    /**
     * The keys of a multi-key command are in a slot that is moving; trying again later succeeds.
     *
     * @since 1.0.0
     */
    TryAgain("TRYAGAIN", FailureClass.Transient),

    /**
     * The cluster cannot serve the slot right now.
     *
     * @since 1.0.0
     */
    ClusterDown("CLUSTERDOWN", FailureClass.Transient),

    /**
     * The keys of a command belong to different hash slots.
     *
     * @since 1.0.0
     */
    CrossSlot("CROSSSLOT", FailureClass.Permanent),

    /**
     * The slot of the key is served by another node of the cluster for good.
     *
     * @since 1.0.0
     */
    Moved("MOVED", FailureClass.Permanent),

    /**
     * The slot of the key is migrating; the command is to be asked of another node once.
     *
     * @since 1.0.0
     */
    Ask("ASK", FailureClass.Permanent),

    /**
     * The script of a digest is not cached by the server.
     *
     * @since 1.0.0
     */
    NoScript("NOSCRIPT", FailureClass.Permanent),

    /**
     * A transaction was discarded because a command of it was refused while it was queued.
     *
     * @since 1.0.0
     */
    ExecAbort("EXECABORT", FailureClass.Permanent),

    /**
     * The server is out of memory and refuses commands that would grow it.
     *
     * @since 1.0.0
     */
    OutOfMemory("OOM", FailureClass.Permanent),

    /**
     * No script or function is running that could be killed.
     *
     * @since 1.0.0
     */
    NotBusy("NOTBUSY", FailureClass.Permanent),

    /**
     * The running script has written and can no longer be killed.
     *
     * @since 1.0.0
     */
    Unkillable("UNKILLABLE", FailureClass.Permanent),

    /**
     * A blocked client was unblocked by `CLIENT UNBLOCK`.
     *
     * @since 1.0.0
     */
    Unblocked("UNBLOCKED", FailureClass.Permanent),

    /**
     * An error whose code Kredis does not know.
     *
     * @since 1.0.0
     */
    Unknown("", FailureClass.Permanent),
    ;

    /**
     * Reading of codes.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val SEPARATOR: Char = ' '

        private val byPrefix: Map<String, ErrorCode> by lazy { entries.associateBy { code -> code.prefix } }

        /**
         * The code the text of an error reply starts with.
         *
         * @param text the text of the error reply.
         * @return the code, or [Unknown] for a word Kredis does not know, an empty text included.
         * @since 1.0.0
         */
        public fun of(text: String): ErrorCode {
            val prefix = text.substringBefore(SEPARATOR)
            if (prefix.isEmpty()) return Unknown
            return byPrefix[prefix] ?: Unknown
        }
    }
}
