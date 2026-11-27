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

package com.davils.kredis.core.command

/**
 * What running a command twice does, which decides when the client may try it again.
 *
 * @since 1.0.0
 */
public enum class Safety {
    /**
     * Running it twice may change the data twice, such as `INCR` or `LPUSH`; it is only tried again when it provably
     * never reached the server.
     *
     * @since 1.0.0
     */
    Unsafe,

    /**
     * Running it twice changes the data once, such as `SET` without options or `DEL`.
     *
     * @since 1.0.0
     */
    Idempotent,

    /**
     * It changes nothing, such as `GET`; it may run on a replica.
     *
     * @since 1.0.0
     */
    ReadOnly,
}
