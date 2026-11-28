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

package com.davils.kredis.cache.internal

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicLongArray
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

@OptIn(ExperimentalAtomicApi::class)
internal class Generations {
    private val stripes = AtomicLongArray(STRIPES)

    private val everything = AtomicLong(0L)

    fun of(key: String): Long = everything.load() + stripes.loadAt(indexOf(key))

    fun changed(key: String) {
        stripes.addAndFetchAt(indexOf(key), 1L)
    }

    fun changedEverything() {
        everything.incrementAndFetch()
    }

    private fun indexOf(key: String): Int = key.hashCode() and STRIPES - 1

    private companion object {
        private const val STRIPES: Int = 256
    }
}
