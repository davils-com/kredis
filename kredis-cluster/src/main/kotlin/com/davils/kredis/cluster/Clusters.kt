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

import com.davils.kredis.cluster.internal.ClientConnector
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Builds a cluster and starts reading its topology from the seeds in the background. The client of every seed is
 * built at once, so a template of [ClusterBuilder.node] that is invalid fails here.
 *
 * @param scope the scope the coroutines of the cluster and of the clients of its nodes run in, as children; cancelling
 *   it ends the cluster.
 * @param dispatcher the dispatcher every coroutine of the cluster and of its nodes runs on.
 * @param configure describes the cluster.
 * @return the cluster, which the caller closes.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description of the cluster or of the
 *   client of a node has errors; every error of the cluster is reported at once.
 * @since 1.0.0
 */
public fun cluster(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    configure: ClusterBuilder.() -> Unit,
): Cluster {
    val builder = ClusterBuilder()
    builder.configure()
    val configuration = builder.build()
    return Cluster(
        configuration = configuration,
        connector = ClientConnector(configuration = configuration, scope = scope, dispatcher = dispatcher),
        parent = scope,
        dispatcher = dispatcher,
    )
}
