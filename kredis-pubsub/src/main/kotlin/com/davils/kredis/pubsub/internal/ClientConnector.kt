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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.pubsub.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kredis.core.Client
import com.davils.kredis.core.failure.ClientFailure

internal class ClientConnector(private val client: Client) : PushConnector {
    override suspend fun connect(): Outcome<PushConnection, ClientFailure> {
        val opened = client.dedicated(isSubscriber = true)
        return opened.map(::DedicatedPushConnection)
    }
}
