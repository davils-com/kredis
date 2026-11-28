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

@file:OptIn(ExperimentalSerializationApi::class)

package com.davils.kredis.serialization.internal

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.descriptors.getContextualDescriptor
import kotlinx.serialization.descriptors.getPolymorphicDescriptors
import kotlinx.serialization.descriptors.nonNullOriginal
import kotlinx.serialization.modules.SerializersModule

internal class DescriptorDepth(private val module: SerializersModule, private val maxDepth: Int) {
    private val tooDeep: Int = maxDepth + 1
    private val depths: MutableMap<SerialDescriptor, Int> = HashMap()
    private val path: MutableSet<SerialDescriptor> = HashSet()

    fun isWithin(descriptor: SerialDescriptor): Boolean = depthOf(descriptor.nonNullOriginal) <= maxDepth

    private fun depthOf(descriptor: SerialDescriptor): Int {
        val known = depths[descriptor] ?: tooDeep.takeIf { descriptor in path }
        if (known != null) return known
        path += descriptor
        val deepest = childrenOf(descriptor).maxOfOrNull { child -> depthOf(child.nonNullOriginal) } ?: 0
        path -= descriptor
        val depth = (levelOf(descriptor) + deepest).coerceAtMost(tooDeep)
        depths[descriptor] = depth
        return depth
    }

    private fun levelOf(descriptor: SerialDescriptor): Int {
        val kind = descriptor.kind
        val isStructure = kind is StructureKind || kind is PolymorphicKind
        return 1.takeIf { isStructure } ?: 0
    }

    private fun childrenOf(descriptor: SerialDescriptor): List<SerialDescriptor> {
        val elements = descriptor.elementDescriptors.toList()
        val contextual = listOfNotNull(module.getContextualDescriptor(descriptor))
        return elements + contextual + module.getPolymorphicDescriptors(descriptor)
    }
}
