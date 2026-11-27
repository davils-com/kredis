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
 * Why a call cannot be served.
 *
 * @since 1.0.0
 */
public enum class UnsupportedReason {
    /**
     * The call needs RESP3, but the connection speaks RESP2.
     *
     * @since 1.0.0
     */
    ProtocolRequired,

    /**
     * The scope the call was made in, such as an exclusive connection or a transaction, has already ended.
     *
     * @since 1.0.0
     */
    ScopeEnded,

    /**
     * The result of a queued command was read before its pipeline or transaction ran.
     *
     * @since 1.0.0
     */
    NotExecuted,

    /**
     * The command changes the state of its connection, such as `SELECT`, `SUBSCRIBE` or `CLIENT TRACKING`, and may
     * only run on a connection of its own.
     *
     * @since 1.0.0
     */
    StatefulCommand,

    /**
     * The command blocks its connection and may only run inside an exclusive scope.
     *
     * @since 1.0.0
     */
    BlockingCommand,

    /**
     * No replica can serve the read and the client may not fall back to the primary.
     *
     * @since 1.0.0
     */
    NoReplica,

    /**
     * The keys of a call belong to different hash slots of a cluster, which one command cannot span.
     *
     * @since 1.0.0
     */
    CrossSlot,

    /**
     * The call holds more commands or arguments than the limits of Kredis allow.
     *
     * @since 1.0.0
     */
    TooLarge,
}
