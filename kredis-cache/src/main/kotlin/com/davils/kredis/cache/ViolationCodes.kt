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

package com.davils.kredis.cache

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of a cache reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name of the cache is invalid.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kredis.cache.invalid-name")

    /**
     * A size is out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_SIZE: ViolationCode = ViolationCode("kredis.cache.invalid-size")

    /**
     * A duration is not positive or not finite.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kredis.cache.invalid-duration")

    /**
     * The near cache needs client tracking, which the client does not have switched on.
     *
     * @since 1.0.0
     */
    public val TRACKING_REQUIRED: ViolationCode = ViolationCode("kredis.cache.tracking-required")
}
