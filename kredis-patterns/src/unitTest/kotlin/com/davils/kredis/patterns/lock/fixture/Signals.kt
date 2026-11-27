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

package com.davils.kredis.patterns.lock.fixture

import com.davils.kredis.core.command.Key
import com.davils.kredis.patterns.internal.ReleaseSignals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

class Signals : ReleaseSignals {
    private val releases = MutableSharedFlow<Key>(extraBufferCapacity = CAPACITY)

    val listened: MutableList<Key> = mutableListOf()

    override fun released(channel: Key): Flow<Unit> {
        val matching = releases.filter { released -> released == channel }
        return matching.map { }.onStart { listened += channel }
    }

    fun release(channel: Key) {
        releases.tryEmit(channel)
    }

    private companion object {
        private const val CAPACITY: Int = 16
    }
}
