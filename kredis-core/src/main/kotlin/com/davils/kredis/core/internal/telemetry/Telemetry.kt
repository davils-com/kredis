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

package com.davils.kredis.core.internal.telemetry

import com.davils.kollect.core.trace.Span
import com.davils.kollect.core.trace.SpanKind
import com.davils.kollect.core.trace.SpanOutcome
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.ServerInfo
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.FailureClass
import com.davils.kredis.core.internal.connection.ConnectionListener
import com.davils.kredis.core.internal.connection.ConnectionObserver
import com.davils.kredis.core.telemetry.ClientEvent
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

@OptIn(ExperimentalAtomicApi::class)
internal class Telemetry(private val configuration: ClientConfiguration) : ConnectionListener, ConnectionObserver {
    private val client: String = configuration.name

    private val settings = configuration.telemetry

    private val meters: Meters? = settings.meters?.let(::Meters)

    private val emitter: Emitter<ClientEvent>? = settings.events?.let { bus -> Emitter(bus, ClientEvent.TOPIC) }

    private val reporter = Reporter(
        root = configuration.logger,
        failures = configuration.failures,
        component = COMPONENT,
        name = client,
    )

    private val log = ClientLog(reporter)

    private val address = configuration.endpoint.address

    private val primary = address.toString()

    private val lastOpen = AtomicReference<ClientFailure?>(null)

    private val closed = AtomicBoolean(false)

    val isMetered: Boolean get() = meters != null

    private val onDropped = AtomicReference<() -> Unit> {}

    val lastOpenFailure: ClientFailure? get() = lastOpen.load()

    fun whenDropped(action: () -> Unit) {
        onDropped.store(action)
    }

    suspend fun <R> traced(
        operation: String,
        batch: Int = 1,
        block: suspend () -> Outcome<R, ClientFailure>,
    ): Outcome<R, ClientFailure> {
        val span = started(operation, batch)
        val began = settings.timeSource.markNow()
        var result: Outcome<R, ClientFailure>? = null
        try {
            result = block()
            return result
        } finally {
            val outcome = outcomeOf(result)
            meters?.run {
                commands.with(client, operation, outcome).increment()
                duration.with(client, outcome).record(began.elapsedNow())
            }
            ended(span, result)
        }
    }

    fun gauges(gauges: ConnectionGauges) {
        val family = meters?.connections ?: return
        family.with(client, SHARED).set(gauges.shared.toDouble())
        family.with(client, POOLED).set(gauges.pooled.toDouble())
        family.with(client, IN_USE).set(gauges.inUse.toDouble())
        family.with(client, DEDICATED).set(gauges.dedicated.toDouble())
        if (closed.load()) forgetGauges()
    }

    override fun orphaned(connection: Long) {
        meters?.run { orphaned.with(client).increment() }
        emit { ClientEvent.ReplyOrphaned(client, connection) }
    }

    override fun lost(node: String, connection: Long, failure: ClientFailure) {
        meters?.run { lost.with(client, node).increment() }
        emit { ClientEvent.ConnectionLost(client = client, node = node, connection = connection, failure = failure) }
    }

    override fun pushDropped(connection: Long) {
        meters?.run { dropped.with(client).increment() }
        onDropped.load().invoke()
    }

    override fun unreadable(cause: Throwable) {
        unexpected(READER, cause)
    }

    override fun opened(node: String, connection: Long, info: ServerInfo, duration: Duration) {
        if (node == primary) lastOpen.store(null)
        meters?.run { connects.with(client, node, OPENED).record(duration) }
        val isDowngraded = info.protocol != configuration.protocol
        emit {
            ClientEvent.Connected(
                client = client,
                node = node,
                connection = connection,
                isDowngraded = isDowngraded,
            )
        }
    }

    override fun failed(node: String, failure: ClientFailure, duration: Duration) {
        if (node == primary) lastOpen.store(failure)
        meters?.run { connects.with(client, node, FAILED).record(duration) }
        emit { ClientEvent.ConnectFailed(client, node, failure) }
    }

    override fun reauthenticationFailed(node: String, connection: Long, failure: ClientFailure) {
        meters?.run { reauthenticationsFailed.with(client, node).increment() }
        emit {
            ClientEvent.ReauthenticationFailed(client = client, node = node, connection = connection, failure = failure)
        }
    }

    fun reauthenticated(connections: Int) {
        emit { ClientEvent.Reauthenticated(client, connections) }
    }

    fun replica(node: String, isServing: Boolean) {
        emit { ClientEvent.ReplicaChanged(client, node, isServing) }
    }

    fun unexpected(loop: String, cause: Throwable) {
        reporter.unexpected(loop, cause)
    }

    fun closed() {
        released()
        emit { ClientEvent.Closed(client) }
    }

    fun released() {
        closed.store(true)
        forgetGauges()
    }

    private fun forgetGauges() {
        val family = meters?.connections ?: return
        listOf(SHARED, POOLED, IN_USE, DEDICATED).forEach { state -> family.remove(client, state) }
    }

    private fun started(operation: String, batch: Int): Span {
        val span = settings.tracer.start(operation, SpanKind.Client)
        span.attribute(key = SYSTEM, value = REDIS)
        span.attribute(key = OPERATION_NAME, value = operation)
        span.attribute(key = NAMESPACE, value = configuration.endpoint.database.toString())
        span.attribute(key = SERVER, value = address.host.toString())
        span.attribute(key = PORT, value = address.port.value.toString())
        if (batch > 1) span.attribute(key = BATCH, value = batch.toString())
        return span
    }

    private fun ended(span: Span, result: Outcome<*, ClientFailure>?) {
        val failure = when (result) {
            is Outcome.Success -> return span.end(SpanOutcome.Ok)
            is Outcome.Failure -> result.failure.toString()
            null -> CANCELLED
        }
        span.attribute(key = FAILURE, value = failure)
        span.end(SpanOutcome.Error)
    }

    private fun emit(event: () -> ClientEvent) {
        val published = event()
        log.write(published)
        emitter?.emit { published }
    }

    private fun outcomeOf(result: Outcome<*, ClientFailure>?): String = when (result) {
        null -> CANCELLED
        is Outcome.Success -> SUCCEEDED
        is Outcome.Failure -> failureOutcomeOf(result.failure)
    }

    private fun failureOutcomeOf(failure: ClientFailure): String {
        val isUncertain = failure.classification == FailureClass.Uncertain
        return REJECTED.takeIf { failure is ClientFailure.Rejected } ?: UNCERTAIN.takeIf { isUncertain } ?: FAILED
    }

    private companion object {
        private const val COMPONENT: String = "client"
        private const val READER: String = "reader"
        private const val SYSTEM: String = "db.system.name"
        private const val REDIS: String = "redis"
        private const val OPERATION_NAME: String = "db.operation.name"
        private const val NAMESPACE: String = "db.namespace"
        private const val SERVER: String = "server.address"
        private const val PORT: String = "server.port"
        private const val BATCH: String = "db.operation.batch.size"
        private const val FAILURE: String = "kredis.failure"
        private const val SUCCEEDED: String = "succeeded"
        private const val FAILED: String = "failed"
        private const val REJECTED: String = "rejected"
        private const val UNCERTAIN: String = "uncertain"
        private const val CANCELLED: String = "cancelled"
        private const val OPENED: String = "opened"
        private const val SHARED: String = "shared"
        private const val POOLED: String = "pooled"
        private const val IN_USE: String = "in_use"
        private const val DEDICATED: String = "dedicated"
    }
}
