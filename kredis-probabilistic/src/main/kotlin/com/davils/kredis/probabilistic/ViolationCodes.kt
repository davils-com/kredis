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

package com.davils.kredis.probabilistic

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the probabilistic commands report when their input is invalid; such a command
 * is never built and its failure is a `ClientFailure.Invalid`.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * An error rate or a probability does not lie strictly between 0 and 1.
     *
     * @since 1.0.0
     */
    public val INVALID_RATE: ViolationCode = ViolationCode("kredis.probabilistic.invalid-rate")

    /**
     * A capacity, a width, a depth, a growth factor, a bucket size, a number of iterations or a compression is out of
     * its range.
     *
     * @since 1.0.0
     */
    public val INVALID_SIZE: ViolationCode = ViolationCode("kredis.probabilistic.invalid-size")

    /**
     * A number is NaN, a fraction lies outside 0 to 1, or a count or a rank is negative.
     *
     * @since 1.0.0
     */
    public val INVALID_NUMBER: ViolationCode = ViolationCode("kredis.probabilistic.invalid-number")

    /**
     * A list of items, counts, values, ranks or sources is empty or longer than [Limits.MAX_ITEMS].
     *
     * @since 1.0.0
     */
    public val INVALID_ITEMS: ViolationCode = ViolationCode("kredis.probabilistic.invalid-items")

    /**
     * Two inputs that must match do not, such as weights that do not weigh every source of a merge.
     *
     * @since 1.0.0
     */
    public val MISMATCH: ViolationCode = ViolationCode("kredis.probabilistic.mismatch")
}
