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

package com.davils.kredis.commands.sortedset

/**
 * Which members `ZADD` adds or updates. Only the combinations Redis accepts exist.
 *
 * @since 1.0.0
 */
public enum class AddCondition {
    /**
     * Adds new members and updates existing ones.
     *
     * @since 1.0.0
     */
    Always,

    /**
     * Only adds new members, as `NX` does.
     *
     * @since 1.0.0
     */
    IfAbsent,

    /**
     * Only updates existing members, as `XX` does.
     *
     * @since 1.0.0
     */
    IfPresent,

    /**
     * Adds new members and updates existing ones only to a greater score, as `GT` does.
     *
     * @since 1.0.0
     */
    IfGreater,

    /**
     * Adds new members and updates existing ones only to a lower score, as `LT` does.
     *
     * @since 1.0.0
     */
    IfLess,

    /**
     * Only updates existing members, and only to a greater score, as `XX GT` does.
     *
     * @since 1.0.0
     */
    IfPresentAndGreater,

    /**
     * Only updates existing members, and only to a lower score, as `XX LT` does.
     *
     * @since 1.0.0
     */
    IfPresentAndLess,
}
