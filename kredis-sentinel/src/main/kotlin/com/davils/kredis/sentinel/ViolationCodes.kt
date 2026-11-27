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

package com.davils.kredis.sentinel

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of a [Sentinel] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name is not 1 to [SentinelBuilder.MAX_NAME_LENGTH] lower case letters, digits, hyphens and underscores in
     * parts joined by dots, each part starting with a letter.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kredis.sentinel.invalid-name")

    /**
     * The name of the monitored primary is empty, longer than [SentinelBuilder.MAX_MASTER_LENGTH] or holds a character
     * that is not printable ASCII or a space.
     *
     * @since 1.0.0
     */
    public val INVALID_MASTER: ViolationCode = ViolationCode("kredis.sentinel.invalid-master")

    /**
     * No sentinel was named, or more than [SentinelBuilder.MAX_SENTINELS].
     *
     * @since 1.0.0
     */
    public val MISSING_SENTINELS: ViolationCode = ViolationCode("kredis.sentinel.missing-sentinels")

    /**
     * A sentinel is neither a host name nor an IP address, uses the port 0 or is named twice.
     *
     * @since 1.0.0
     */
    public val INVALID_SENTINEL: ViolationCode = ViolationCode("kredis.sentinel.invalid-sentinel")

    /**
     * The interval of the refresh is not positive and finite.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kredis.sentinel.invalid-duration")

    /**
     * An entry of the address map names an invalid host, the port 0 or an address that is mapped twice.
     *
     * @since 1.0.0
     */
    public val INVALID_ADDRESS_MAP: ViolationCode = ViolationCode("kredis.sentinel.invalid-address-map")
}
