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

private const val RESP2_VERSION: Int = 2
private const val RESP3_VERSION: Int = 3

/**
 * A version of the protocol of Redis a connection speaks.
 *
 * @property version the number `HELLO` names the version by.
 * @since 1.0.0
 */
public enum class Protocol(public val version: Int) {
    /**
     * RESP2: no maps, sets or pushes; Pub/Sub needs a connection of its own and client tracking is not available.
     *
     * @since 1.0.0
     */
    Resp2(RESP2_VERSION),

    /**
     * RESP3: typed replies and push messages on the same connection; the default.
     *
     * @since 1.0.0
     */
    Resp3(RESP3_VERSION),
}
