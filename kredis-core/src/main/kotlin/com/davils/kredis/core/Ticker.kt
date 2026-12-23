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

package com.davils.kredis.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * Runs an action again and again in a scope of the caller: after [initialDelay] and then [interval] after the end of
 * the previous run. A run that fails is reported and contained, so the next one still runs; nothing outlives the scope.
 *
 * @since 1.0.0
 */
@DavilsInternal
public object Ticker {
    /**
     * Starts the ticker.
     *
     * @param scope the scope the ticker runs in; cancelling it stops the ticker.
     * @param interval the pause after every run.
     * @param initialDelay the pause before the first run; [interval] by default.
     * @param onFailure is told what a run threw; it must not throw itself.
     * @param action the action.
     * @return the job of the ticker.
     * @since 1.0.0
     */
    public fun start(
        scope: CoroutineScope,
        interval: Duration,
        initialDelay: Duration = interval,
        onFailure: (Throwable) -> Unit,
        action: suspend () -> Unit,
    ): Job = scope.launch {
        delay(initialDelay)
        while (true) {
            attempted { action() }.onFailure(onFailure)
            delay(interval)
        }
    }
}
