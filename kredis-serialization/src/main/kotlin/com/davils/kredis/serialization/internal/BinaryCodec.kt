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

package com.davils.kredis.serialization.internal

import com.davils.kore.core.failure.contained
import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.serialization.DecodeLimits
import kotlinx.io.bytestring.ByteString
import kotlinx.serialization.BinaryFormat
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.protobuf.ProtoBuf

internal class BinaryCodec<T> private constructor(
    private val serializer: KSerializer<T>,
    private val format: BinaryFormat,
    private val limits: DecodeLimits,
    private val isCbor: Boolean,
) : Codec<T> {
    override fun encode(value: T): ByteString = ByteString(format.encodeToByteArray(serializer, value))

    override fun decode(bytes: ByteString): DecodeResult<T> {
        if (bytes.size > limits.maxBytes) return DecodeResult.Rejected(TOO_LARGE)
        val array = bytes.toByteArray()
        val nesting = Nesting.WITHIN.takeUnless { isCbor } ?: CborNesting(array, limits.maxDepth).scan()
        return when (nesting) {
            Nesting.WITHIN -> decoded(array)
            Nesting.TOO_DEEP -> DecodeResult.Rejected(TOO_DEEP)
            Nesting.MALFORMED -> DecodeResult.Rejected(UNREADABLE)
        }
    }

    private fun decoded(array: ByteArray): DecodeResult<T> {
        val decoded = contained { format.decodeFromByteArray(serializer, array) }
        return decoded.fold(
            onSuccess = { value -> DecodeResult.Decoded(value) },
            onFailure = { DecodeResult.Rejected(UNREADABLE) },
        )
    }

    companion object {
        private const val TOO_LARGE: String = "the value exceeds the size limit of the codec"
        private const val TOO_DEEP: String = "the value nests deeper than the limit of the codec"
        private const val UNREADABLE: String = "the bytes hold no value of the expected type"

        @OptIn(ExperimentalSerializationApi::class)
        fun <T> of(serializer: KSerializer<T>, format: BinaryFormat, limits: DecodeLimits): BinaryCodec<T> {
            val isCbor = format is Cbor
            require(isCbor || format is ProtoBuf) { "A binary codec reads CBOR or ProtoBuf only" }
            val depth = DescriptorDepth(module = format.serializersModule, maxDepth = limits.maxDepth)
            require(isCbor || depth.isWithin(serializer.descriptor)) {
                "A ProtoBuf codec needs a type that is not recursive and nests at most ${limits.maxDepth} structures"
            }
            return BinaryCodec(serializer = serializer, format = format, limits = limits, isCbor = isCbor)
        }
    }
}
