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

package com.davils.kredis.core

/**
 * The hard limits of Kredis. A configuration is checked against them, and so is every input of a call before work that
 * grows with it; nothing is truncated silently.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The longest host name, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_HOST_LENGTH: Int = 253

    /**
     * The highest database number a client selects.
     *
     * @since 1.0.0
     */
    public const val MAX_DATABASE: Int = 65_535

    /**
     * The longest name of a client, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_NAME_LENGTH: Int = 64

    /**
     * The longest name a connection announces to the server through `CLIENT SETNAME`, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_CLIENT_NAME_LENGTH: Int = 128

    /**
     * The most connections a client shares between its calls.
     *
     * @since 1.0.0
     */
    public const val MAX_MULTIPLEXING: Int = 64

    /**
     * The most connections of a pool.
     *
     * @since 1.0.0
     */
    public const val MAX_POOL_SIZE: Int = 1_024

    /**
     * The most replicas of a client.
     *
     * @since 1.0.0
     */
    public const val MAX_REPLICAS: Int = 16

    /**
     * The most commands of one pipeline or transaction.
     *
     * @since 1.0.0
     */
    public const val MAX_PIPELINE_COMMANDS: Int = 100_000

    /**
     * The most arguments of one command.
     *
     * @since 1.0.0
     */
    public const val MAX_ARGUMENTS: Int = 1_048_576

    /**
     * The most push messages a connection keeps for a reader before it drops the oldest.
     *
     * @since 1.0.0
     */
    public const val MAX_PUSH_CAPACITY: Int = 65_536

    /**
     * The most bytes of push messages a connection keeps for a reader before it drops the oldest.
     *
     * @since 1.0.0
     */
    public const val MAX_PUSH_BUFFER_BYTES: Int = 1_024 * 1_024 * 1_024

    /**
     * The most prefixes client tracking broadcasts for.
     *
     * @since 1.0.0
     */
    public const val MAX_TRACKING_PREFIXES: Int = 64

    /**
     * The most commands every new connection sends after its handshake.
     *
     * @since 1.0.0
     */
    public const val MAX_SETUP_COMMANDS: Int = 16

    /**
     * The longest bulk string a reply may carry, in bytes: 512 MiB, the largest string Redis stores.
     *
     * @since 1.0.0
     */
    public const val MAX_BULK_LENGTH: Int = 512 * 1_024 * 1_024

    /**
     * The most elements of one aggregate of a reply.
     *
     * @since 1.0.0
     */
    public const val MAX_AGGREGATE_SIZE: Int = 16 * 1_024 * 1_024

    /**
     * The deepest nesting of aggregates in a reply.
     *
     * @since 1.0.0
     */
    public const val MAX_DEPTH: Int = 128

    /**
     * The longest line of a reply, in bytes.
     *
     * @since 1.0.0
     */
    public const val MAX_LINE_LENGTH: Int = 1_024 * 1_024
}
