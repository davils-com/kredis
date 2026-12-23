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

import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.UpDownCounter
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.pubsub.PubSubConfiguration
import com.davils.kredis.pubsub.PubSubEvent

internal class Telemetry(configuration: PubSubConfiguration, private val client: String) {
    private val reporter = Reporter(
        root = configuration.logger,
        failures = configuration.failures,
        component = COMPONENT,
        name = client,
    )

    private val log = PubSubLog(reporter)

    private val meters: Meters? = configuration.meters?.let(::Meters)

    private val deliveries: Counter? = meters?.run { messages.with(client) }

    private val drops: Counter? = meters?.run { dropped.with(client) }

    private val reconnections: Counter? = meters?.run { reconnects.with(client) }

    private val subscriptions: UpDownCounter? = meters?.run { subscribers.with(client) }

    private val emitter: Emitter<PubSubEvent>? =
        configuration.events?.let { bus -> Emitter(bus, PubSubEvent.TOPIC) }

    fun delivered() {
        deliveries?.increment()
    }

    fun dropped() {
        drops?.increment()
    }

    fun joined() {
        subscriptions?.increment()
    }

    fun left() {
        subscriptions?.decrement()
    }

    fun subscribed(topics: Int, isResubscribed: Boolean) {
        if (isResubscribed) reconnections?.increment()
        emit { PubSubEvent.Subscribed(client = client, topics = topics, isResubscribed = isResubscribed) }
    }

    fun connectFailed(failure: ClientFailure) {
        emit { PubSubEvent.ConnectFailed(client, failure) }
    }

    fun lost(failure: ClientFailure?) {
        emit { PubSubEvent.ConnectionLost(client, failure) }
    }

    fun unsupported(protocol: Protocol?) {
        emit { PubSubEvent.Unsupported(client, protocol) }
    }

    fun unexpected(loop: String, cause: Throwable) {
        reporter.unexpected(loop, cause)
    }

    fun closed() {
        emit { PubSubEvent.Closed(client) }
    }

    private fun emit(event: () -> PubSubEvent) {
        val published = event()
        log.write(published)
        emitter?.emit { published }
    }

    companion object {
        const val SUBSCRIPTIONS: String = "subscriptions"

        private const val COMPONENT: String = "pubsub"
    }
}
