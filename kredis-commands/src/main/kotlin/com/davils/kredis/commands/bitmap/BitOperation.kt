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

package com.davils.kredis.commands.bitmap

/**
 * An operation of `BITOP`.
 *
 * @since 1.0.0
 */
public enum class BitOperation {
    /**
     * The bitwise and of every source.
     *
     * @since 1.0.0
     */
    And,

    /**
     * The bitwise or of every source.
     *
     * @since 1.0.0
     */
    Or,

    /**
     * The bitwise exclusive or of every source.
     *
     * @since 1.0.0
     */
    Xor,

    /**
     * The bitwise negation of a single source; Redis refuses more than one.
     *
     * @since 1.0.0
     */
    Not,
}
