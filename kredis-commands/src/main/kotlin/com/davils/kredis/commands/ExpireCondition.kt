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

package com.davils.kredis.commands

/**
 * Whether a new expiry replaces the one a key or a field has.
 *
 * @since 1.0.0
 */
public enum class ExpireCondition {
    /**
     * Sets the expiry in any case.
     *
     * @since 1.0.0
     */
    Always,

    /**
     * Sets it only when there is no expiry yet, as `NX` does.
     *
     * @since 1.0.0
     */
    IfNoExpiry,

    /**
     * Sets it only when there is an expiry already, as `XX` does.
     *
     * @since 1.0.0
     */
    IfExpiring,

    /**
     * Sets it only when it is later than the one there is, as `GT` does; no expiry counts as infinitely late.
     *
     * @since 1.0.0
     */
    IfLater,

    /**
     * Sets it only when it is earlier than the one there is, as `LT` does; no expiry counts as infinitely late.
     *
     * @since 1.0.0
     */
    IfEarlier,
}
