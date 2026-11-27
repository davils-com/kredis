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

package com.davils.kredis.patterns.lock

import com.davils.kredis.core.command.Commands
import com.davils.kredis.patterns.internal.PubSubSignals
import com.davils.kredis.patterns.internal.ReleaseSignals
import com.davils.kredis.patterns.internal.SilentSignals

/**
 * Builds locks on [commands]. Nothing is sent until the first lock is taken.
 *
 * @param commands what runs the scripts of the locks, such as a client; a transaction does not fit, because a lock
 *   must be answered at once.
 * @param configure describes the locks.
 * @return the locks.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description has errors; every error is
 *   reported at once.
 * @since 1.0.0
 */
public fun locks(commands: Commands, configure: LocksBuilder.() -> Unit = {}): Locks {
    val builder = LocksBuilder()
    builder.configure()
    val configuration = builder.build()
    val signals: ReleaseSignals = configuration.pubSub?.let(::PubSubSignals) ?: SilentSignals
    return Locks(configuration = configuration, commands = commands, signals = signals)
}
