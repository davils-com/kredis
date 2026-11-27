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

package com.davils.kredis.commands.key

/**
 * The type of the value under a key, as `TYPE` names it.
 *
 * @since 1.0.0
 */
public enum class KeyType {
    /**
     * The key does not exist.
     *
     * @since 1.0.0
     */
    None,

    /**
     * A string, which also holds bitmaps and HyperLogLogs.
     *
     * @since 1.0.0
     */
    String,

    /**
     * A list.
     *
     * @since 1.0.0
     */
    List,

    /**
     * A set.
     *
     * @since 1.0.0
     */
    Set,

    /**
     * A sorted set, which also holds geo indexes.
     *
     * @since 1.0.0
     */
    SortedSet,

    /**
     * A hash.
     *
     * @since 1.0.0
     */
    Hash,

    /**
     * A stream.
     *
     * @since 1.0.0
     */
    Stream,

    /**
     * Any other type, such as the type of a module.
     *
     * @since 1.0.0
     */
    Other,
}
