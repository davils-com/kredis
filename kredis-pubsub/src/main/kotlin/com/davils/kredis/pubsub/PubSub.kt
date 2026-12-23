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

package com.davils.kredis.pubsub

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.pubsub.internal.Pacer
import com.davils.kredis.pubsub.internal.PushConnection
import com.davils.kredis.pubsub.internal.PushConnector
import com.davils.kredis.pubsub.internal.Pushes
import com.davils.kredis.pubsub.internal.Refusal
import com.davils.kredis.pubsub.internal.Registry
import com.davils.kredis.pubsub.internal.Sink
import com.davils.kredis.pubsub.internal.Subscription
import com.davils.kredis.pubsub.internal.Telemetry
import com.davils.kredis.pubsub.internal.Topic
import com.davils.kredis.pubsub.internal.TopicKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * The Pub/Sub of a client: subscriptions to channels, patterns and shard channels as cold flows. Every flow
 * subscribes while it is collected and unsubscribes when its collection ends; topics are counted, so the server sees
 * one subscription however many flows share a topic. All subscriptions share one connection of their own, which is
 * opened with the first subscription, opened again after a backoff whenever it breaks and then subscribes every topic
 * again; messages published while it was down are lost. Every subscriber has a buffer of its own, and a subscriber
 * that falls behind loses messages as [PubSubConfiguration.overflow] decides instead of stalling the others; every
 * lost message is counted. It works on RESP3 and on RESP2, where the connection carries nothing but subscriptions;
 * a connection whose protocol is unknown turns it [PubSubState.Unsupported]. When the server refuses a subscription,
 * such as a channel the ACL denies, only the flows that asked for a refused topic end, with a
 * [SubscriptionRefusedException]; the connection and every other subscription carry on. The backoff between
 * reconnects starts over only once the server confirmed a subscription, so a connection that breaks right after it
 * opened is opened again ever more slowly.
 *
 * A Pub/Sub is safe to use from many coroutines at once. It runs its one coroutine in a child of the scope it was
 * built with; closing it, closing its client or cancelling that scope ends it. It never logs and never shows a
 * channel, a pattern or a payload in its telemetry.
 *
 * @property configuration the configuration.
 * @param connector opens the subscriber connection.
 * @param parent the scope the coroutine of the Pub/Sub runs in, as a child.
 * @param client the name of the client, for the telemetry.
 * @since 1.0.0
 */
@OptIn(ExperimentalAtomicApi::class)
public class PubSub internal constructor(
    public val configuration: PubSubConfiguration,
    private val connector: PushConnector,
    parent: CoroutineScope,
    client: String,
) : AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])

    private val scope = CoroutineScope(parent.coroutineContext + job)

    private val mutableState = MutableStateFlow(PubSubState.Idle)

    private val registry = Registry()

    private val lock = Mutex()

    private val current = AtomicReference<PushConnection?>(null)

    private val telemetry = Telemetry(configuration, client)

    private val pacer = Pacer(configuration.backoff)

    /**
     * The lifecycle of the Pub/Sub and its subscriber connection.
     *
     * @since 1.0.0
     */
    public val state: StateFlow<PubSubState> = mutableState.asStateFlow()

    private val loop: Job = scope.launch(start = CoroutineStart.LAZY) { run() }

    /**
     * Subscribes [channels] while the flow is collected.
     *
     * @param channels the channels, 1 to [MAX_TOPICS], none of them empty.
     * @return a cold flow of the messages of the channels; it completes when the Pub/Sub closes.
     * @throws com.davils.kore.core.validation.report.ValidationException if [channels] is empty, too long or holds
     *   an empty channel.
     * @since 1.0.0
     */
    public fun subscribe(channels: List<Key>): Flow<Message> = flowOf(TopicKind.Channel, channels.map(Key::bytes))

    /**
     * Subscribes [patterns] while the flow is collected.
     *
     * @param patterns globs of channels, such as those of [Keyspace], 1 to [MAX_TOPICS], none of them empty; escape
     *   text from input through [Keyspace.literal].
     * @return a cold flow of the messages of the matching channels as [Message.Matched]; it completes when the
     *   Pub/Sub closes.
     * @throws com.davils.kore.core.validation.report.ValidationException if [patterns] is empty, too long or holds
     *   an empty pattern.
     * @since 1.0.0
     */
    public fun subscribePatterns(patterns: List<String>): Flow<Message> =
        flowOf(TopicKind.Pattern, patterns.map(String::encodeToByteString))

    /**
     * Subscribes the shard channels [channels] while the flow is collected.
     *
     * @param channels the shard channels, 1 to [MAX_TOPICS], none of them empty.
     * @return a cold flow of the messages of the shard channels as [Message.Sharded]; it completes when the Pub/Sub
     *   closes.
     * @throws com.davils.kore.core.validation.report.ValidationException if [channels] is empty, too long or holds
     *   an empty channel.
     * @since 1.0.0
     */
    public fun subscribeShards(channels: List<Key>): Flow<Message> = flowOf(TopicKind.Shard, channels.map(Key::bytes))

    /**
     * Closes the subscriber connection, completes every flow and ends the coroutine of the Pub/Sub; later
     * subscriptions complete at once. Closing twice does nothing.
     *
     * @since 1.0.0
     */
    override fun close() {
        val previous = mutableState.getAndUpdate { PubSubState.Closed }
        if (previous == PubSubState.Closed) return
        job.cancel()
        current.exchange(null)?.close()
        ended()
        telemetry.closed()
    }

    override fun toString(): String = "PubSub(${state.value}, ${registry.size} subscribers)"

    private fun flowOf(kind: TopicKind, names: List<ByteString>): Flow<Message> {
        val topics = Subscription.of(kind = kind, names = names, maxTopics = MAX_TOPICS)
        return flow {
            val sink = Sink(topics, channelOf())
            register(sink)
            try {
                emitAll(sink.channel)
            } finally {
                withContext(NonCancellable) { unregister(sink) }
            }
        }
    }

    private fun channelOf(): Channel<Message> = Channel(
        capacity = configuration.bufferCapacity,
        onBufferOverflow = overflows.getValue(configuration.overflow),
        onUndeliveredElement = { telemetry.dropped() },
    )

    private suspend fun register(sink: Sink) {
        lock.withLock { admitted(sink) }
        loop.start()
    }

    private suspend fun admitted(sink: Sink) {
        val added = registry.register(sink)
        if (state.value in finished) return refused(sink)
        telemetry.joined()
        current.load()?.let { connection -> posted(connection, added, isSubscribing = true) }
    }

    private fun refused(sink: Sink) {
        registry.unregister(sink)
        sink.close()
    }

    private suspend fun unregister(sink: Sink) {
        sink.close()
        lock.withLock { released(sink) }
    }

    private suspend fun released(sink: Sink) {
        val removed = registry.unregister(sink) ?: return
        telemetry.left()
        current.load()?.let { connection -> posted(connection, removed, isSubscribing = false) }
    }

    private suspend fun run() {
        var hasServed = false
        while (state.value !in finished) {
            moved(PubSubState.Reconnecting.takeIf { hasServed } ?: PubSubState.Connecting)
            hasServed = cycle(hasServed)
        }
    }

    private fun moved(next: PubSubState) {
        mutableState.update { previous -> previous.takeIf { known -> known in finished } ?: next }
    }

    private suspend fun cycle(hasServed: Boolean): Boolean = when (val opened = connector.connect()) {
        is Outcome.Failure -> failed(opened.failure, hasServed)
        is Outcome.Success -> served(opened.value, hasServed)
    }

    private suspend fun failed(failure: ClientFailure, hasServed: Boolean): Boolean {
        if (failure == ClientFailure.Closed) {
            close()
            return hasServed
        }
        telemetry.connectFailed(failure)
        pacer.pause()
        return hasServed
    }

    private suspend fun served(connection: PushConnection, hasServed: Boolean): Boolean {
        if (connection.protocol == null) return unsupported(connection)
        try {
            listened(connection, hasServed)
        } finally {
            val _ = current.compareAndExchange(connection, null)
            connection.close()
        }
        moved(PubSubState.Reconnecting)
        telemetry.lost(connection.failure)
        pacer.pause()
        return true
    }

    private suspend fun listened(connection: PushConnection, hasServed: Boolean) {
        val topics = lock.withLock { attached(connection) } ?: return
        moved(PubSubState.Subscribed)
        telemetry.subscribed(topics = topics, isResubscribed = hasServed)
        connection.pushes.collect { push -> handled(connection, push) }
    }

    private suspend fun handled(connection: PushConnection, push: Reply.Push) {
        if (Pushes.isConfirmation(push)) pacer.reset()
        val refusal = Pushes.refusal(push) ?: return dispatched(push)
        lock.withLock { refused(connection, refusal) }
    }

    private suspend fun refused(connection: PushConnection, refusal: Refusal) {
        val affected = registry.all.filter { sink -> sink.topics.any(refusal.topics::contains) }
        affected.forEach { sink ->
            val removed = registry.unregister(sink) ?: return@forEach
            telemetry.left()
            sink.fail(refusal.failure)
            posted(connection, removed - refusal.topics, isSubscribing = false)
        }
    }

    private suspend fun attached(connection: PushConnection): Int? {
        if (state.value in finished) return null
        current.store(connection)
        val topics = LinkedHashSet<Topic>()
        registry.all.forEach { sink ->
            val fresh = sink.topics - topics
            topics += fresh
            posted(connection, fresh, isSubscribing = true)
        }
        return topics.size
    }

    private fun unsupported(connection: PushConnection): Boolean {
        connection.close()
        moved(PubSubState.Unsupported)
        telemetry.unsupported(connection.protocol)
        ended()
        return false
    }

    private fun ended() {
        registry.all.forEach(Sink::close)
    }

    private fun dispatched(push: Reply.Push) {
        val delivery = Pushes.delivery(push) ?: return
        registry.sinksOf(delivery.topic).forEach { sink ->
            val sent = sink.channel.trySend(delivery.message)
            if (sent.isSuccess) telemetry.delivered()
            if (sent.isFailure) telemetry.dropped()
        }
    }

    private suspend fun posted(connection: PushConnection, topics: Set<Topic>, isSubscribing: Boolean) {
        topics.groupBy(Topic::kind).forEach { (kind, grouped) ->
            val name = kind.subscribe.takeIf { isSubscribing } ?: kind.unsubscribe
            grouped.chunked(BATCH).forEach { batch ->
                connection.post(command(name, Decoders.unit) { batch.forEach { topic -> bytes(topic.name) } })
            }
        }
    }

    /**
     * The limits of a subscription.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most channels, patterns or shard channels one flow subscribes.
         *
         * @since 1.0.0
         */
        public const val MAX_TOPICS: Int = 4_096

        private const val BATCH: Int = 1_024

        private val finished: Set<PubSubState> = setOf(PubSubState.Closed, PubSubState.Unsupported)

        private val overflows: Map<Overflow, BufferOverflow> = mapOf(
            Overflow.DropOldest to BufferOverflow.DROP_OLDEST,
            Overflow.DropLatest to BufferOverflow.SUSPEND,
        )
    }
}
