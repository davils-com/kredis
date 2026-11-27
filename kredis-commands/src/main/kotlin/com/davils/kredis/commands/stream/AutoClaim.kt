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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.commands.stream

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * What `XAUTOCLAIM` claimed.
 *
 * @property next the id to continue from, [StreamId.ZERO] when the whole pending list was walked.
 * @param entries the claimed entries.
 * @param deleted the ids of pending entries that no longer exist and were removed from the pending list.
 * @since 1.0.0
 */
public class AutoClaim(public val next: StreamId, entries: List<StreamEntry>, deleted: List<StreamId>) {
    /**
     * The claimed entries.
     *
     * @since 1.0.0
     */
    public val entries: List<StreamEntry> = entries.immutableList()

    /**
     * The ids of pending entries that no longer exist.
     *
     * @since 1.0.0
     */
    public val deleted: List<StreamId> = deleted.immutableList()

    override fun equals(other: Any?): Boolean =
        other is AutoClaim && other.next == next && other.entries == entries && other.deleted == deleted

    override fun hashCode(): Int = listOf(next, entries, deleted).hashCode()

    override fun toString(): String = "AutoClaim($next, ${entries.size} entries, ${deleted.size} deleted)"
}
