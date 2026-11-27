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

package com.davils.kredis.core.tracking

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlinx.io.bytestring.ByteString

/**
 * Switches on client tracking, the server side of client-side caching: every multiplexed connection of the client
 * sends `CLIENT TRACKING ON`, and the server tells the client through push messages when a key changes. A near cache,
 * such as the one of `kredis-cache`, listens to these invalidations; a connection that breaks invalidates everything,
 * because the server forgets what it tracked for it. Tracking needs RESP3.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TrackingBuilder internal constructor() : ValidatingBuilder<TrackingConfiguration>() {
    override val subject: String get() = "tracking"

    internal val prefixes: MutableList<ByteString> = mutableListOf()

    /**
     * Whether tracking is on; off by default.
     *
     * @since 1.0.0
     */
    public var isEnabled: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the server decides which keys the client hears about; [TrackingMode.Default] by default.
     *
     * @since 1.0.0
     */
    public var mode: TrackingMode = TrackingMode.Default
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the client does not hear about the keys it changed itself; off by default.
     *
     * @since 1.0.0
     */
    public var isNoLoop: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds a prefix [TrackingMode.Broadcast] reports the changes of, at most `Limits.MAX_TRACKING_PREFIXES`; no prefix
     * reports every key. Prefixes must not overlap.
     *
     * @param prefix the prefix.
     * @since 1.0.0
     */
    public fun prefix(prefix: ByteString) {
        checkOpen()
        prefixes += prefix
    }

    override fun assemble(): TrackingConfiguration = TrackingConfiguration(this)
}
