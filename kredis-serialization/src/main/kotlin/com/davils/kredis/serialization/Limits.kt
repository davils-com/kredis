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

package com.davils.kredis.serialization

/**
 * The hard limits of the codecs of Kredis.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The most bytes a codec decodes at once: 512 MiB, the largest string Redis stores.
     *
     * @since 1.0.0
     */
    public const val MAX_BYTES: Int = 512 * 1_024 * 1_024

    /**
     * The deepest nesting of a JSON or CBOR value a codec decodes, and of the type of a ProtoBuf codec.
     *
     * @since 1.0.0
     */
    public const val MAX_DEPTH: Int = 512

    /**
     * The longest JSONPath, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_PATH_LENGTH: Int = 4_096
}
