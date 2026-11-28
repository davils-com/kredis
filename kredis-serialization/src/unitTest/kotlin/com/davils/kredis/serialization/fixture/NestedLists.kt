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

package com.davils.kredis.serialization.fixture

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

internal object NestedLists : KSerializer<List<*>> {
    override val descriptor: SerialDescriptor = ListSerializer(Int.serializer()).descriptor

    override fun deserialize(decoder: Decoder): List<*> = decoder.decodeSerializableValue(ListSerializer(this))

    override fun serialize(encoder: Encoder, value: List<*>) {
        encoder.encodeSerializableValue(ListSerializer(this), value.filterIsInstance<List<*>>())
    }
}
