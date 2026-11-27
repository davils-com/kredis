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

package com.davils.kredis.pubsub

/**
 * The lifecycle of a [PubSub] and its subscriber connection.
 *
 * @since 1.0.0
 */
public enum class PubSubState {
    /**
     * Nothing was subscribed yet, so no connection was opened.
     *
     * @since 1.0.0
     */
    Idle,

    /**
     * The first subscriber connection is being opened.
     *
     * @since 1.0.0
     */
    Connecting,

    /**
     * The subscriber connection is open and every topic of every subscriber is subscribed.
     *
     * @since 1.0.0
     */
    Subscribed,

    /**
     * The subscriber connection broke or could not be opened and is opened again after a backoff; messages
     * published meanwhile are lost.
     *
     * @since 1.0.0
     */
    Reconnecting,

    /**
     * The server or the client speaks RESP2, on which the replies to `SUBSCRIBE` cannot be told from push messages;
     * every subscription was completed and new ones complete at once.
     *
     * @since 1.0.0
     */
    Unsupported,

    /**
     * The Pub/Sub or its client was closed; every subscription was completed and new ones complete at once.
     *
     * @since 1.0.0
     */
    Closed,
}
