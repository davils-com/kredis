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

package com.davils.kredis.core.replica

/**
 * Where a read-only command runs.
 *
 * @since 1.0.0
 */
public enum class ReadFrom {
    /**
     * Always on the primary; the default.
     *
     * @since 1.0.0
     */
    Primary,

    /**
     * On a replica that serves, or on the primary when none does.
     *
     * @since 1.0.0
     */
    PreferReplica,

    /**
     * Only on a replica; the read fails when none serves.
     *
     * @since 1.0.0
     */
    Replica,
}
