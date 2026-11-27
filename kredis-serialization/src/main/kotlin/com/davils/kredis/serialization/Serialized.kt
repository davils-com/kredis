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

import com.davils.kredis.core.codec.Codec
import com.davils.kredis.serialization.internal.BinaryCodec
import com.davils.kredis.serialization.internal.TextCodec
import kotlinx.serialization.BinaryFormat
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.serializer

/**
 * Codecs of Kredis from the serializers of kotlinx-serialization. Every codec checks the size of the bytes before it
 * decodes them and, for JSON, their nesting; bytes past a limit and bytes the format cannot read become a
 * `DecodeResult.Rejected` that names neither the bytes nor the type. Encoding runs the serializer of the caller, which
 * may throw for a value it cannot write.
 *
 * @since 1.0.0
 */
public object Serialized {
    /**
     * A codec of JSON.
     *
     * @param T the type of the values.
     * @param serializer the serializer of the values.
     * @param format the JSON format; `Json` by default, which refuses unknown keys.
     * @param limits the limits of decoding.
     * @return the codec.
     * @since 1.0.0
     */
    public fun <T> json(
        serializer: KSerializer<T>,
        format: Json = Json,
        limits: DecodeLimits = DecodeLimits.DEFAULT,
    ): Codec<T> = TextCodec(serializer = serializer, format = format, limits = limits)

    /**
     * A codec of JSON for a type with a serializer.
     *
     * @param T the type of the values.
     * @param format the JSON format; `Json` by default.
     * @param limits the limits of decoding.
     * @return the codec.
     * @since 1.0.0
     */
    public inline fun <reified T> json(format: Json = Json, limits: DecodeLimits = DecodeLimits.DEFAULT): Codec<T> =
        json(serializer(), format, limits)

    /**
     * A codec of CBOR in the default configuration of kotlinx-serialization.
     *
     * @param T the type of the values.
     * @param serializer the serializer of the values.
     * @param limits the limits of decoding.
     * @return the codec.
     * @since 1.0.0
     */
    @OptIn(ExperimentalSerializationApi::class)
    public fun <T> cbor(serializer: KSerializer<T>, limits: DecodeLimits = DecodeLimits.DEFAULT): Codec<T> =
        binary(serializer = serializer, format = Cbor, limits = limits)

    /**
     * A codec of ProtoBuf in the default configuration of kotlinx-serialization.
     *
     * @param T the type of the values.
     * @param serializer the serializer of the values.
     * @param limits the limits of decoding.
     * @return the codec.
     * @since 1.0.0
     */
    @OptIn(ExperimentalSerializationApi::class)
    public fun <T> protobuf(serializer: KSerializer<T>, limits: DecodeLimits = DecodeLimits.DEFAULT): Codec<T> =
        binary(serializer = serializer, format = ProtoBuf, limits = limits)

    /**
     * A codec of any binary format of kotlinx-serialization, such as a configured `Cbor` or `ProtoBuf`.
     *
     * @param T the type of the values.
     * @param serializer the serializer of the values.
     * @param format the format.
     * @param limits the limits of decoding.
     * @return the codec.
     * @since 1.0.0
     */
    public fun <T> binary(
        serializer: KSerializer<T>,
        format: BinaryFormat,
        limits: DecodeLimits = DecodeLimits.DEFAULT,
    ): Codec<T> = BinaryCodec(serializer = serializer, format = format, limits = limits)
}
