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

package com.davils.kredis.core.failure

/**
 * Why no server could be found to serve a call.
 *
 * @since 1.0.0
 */
public enum class UnavailableReason {
    /**
     * No sentinel named a primary that confirmed its role.
     *
     * @since 1.0.0
     */
    NoPrimary,

    /**
     * No node of the known topology of a cluster serves the hash slot of the call.
     *
     * @since 1.0.0
     */
    SlotUnserved,
}
