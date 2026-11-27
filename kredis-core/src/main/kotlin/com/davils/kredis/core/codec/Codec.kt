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

package com.davils.kredis.core.codec

import com.davils.kredis.core.reply.DecodeResult
import kotlinx.io.bytestring.ByteString

/**
 * Turns values into the bytes Redis stores and back. A codec runs on the dispatcher of the client and must not
 * block; it decodes bytes the server sent, which may come from anyone who can write the key.
 *
 * @since 1.0.0
 */
public interface Codec<T> {
    /**
     * The bytes of [value].
     *
     * @param value the value.
     * @return the bytes.
     * @since 1.0.0
     */
    public fun encode(value: T): ByteString

    /**
     * The value of [bytes].
     *
     * @param bytes the bytes.
     * @return the value, or why the bytes hold none.
     * @since 1.0.0
     */
    public fun decode(bytes: ByteString): DecodeResult<T>
}
