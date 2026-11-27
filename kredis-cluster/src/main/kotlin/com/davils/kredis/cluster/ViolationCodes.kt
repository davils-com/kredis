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

package com.davils.kredis.cluster

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of a [Cluster] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name of the cluster is not 1 to [ClusterBuilder.MAX_NAME_LENGTH] lower case letters, digits, hyphens and
     * underscores in parts joined by dots, each part starting with a letter.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kredis.cluster.invalid-name")

    /**
     * No seed was named, or more than [ClusterBuilder.MAX_SEEDS].
     *
     * @since 1.0.0
     */
    public val MISSING_SEEDS: ViolationCode = ViolationCode("kredis.cluster.missing-seeds")

    /**
     * A seed is neither a host name nor an IP address, uses the port 0 or is named twice.
     *
     * @since 1.0.0
     */
    public val INVALID_SEED: ViolationCode = ViolationCode("kredis.cluster.invalid-seed")

    /**
     * The interval of the topology refresh is not positive and finite.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kredis.cluster.invalid-duration")

    /**
     * The number of redirects a command may follow is smaller than 1 or larger than [ClusterBuilder.MAX_REDIRECTS].
     *
     * @since 1.0.0
     */
    public val INVALID_REDIRECTS: ViolationCode = ViolationCode("kredis.cluster.invalid-redirects")

    /**
     * An entry of the address map names an invalid host, the port 0 or an address that is mapped twice.
     *
     * @since 1.0.0
     */
    public val INVALID_ADDRESS_MAP: ViolationCode = ViolationCode("kredis.cluster.invalid-address-map")
}
