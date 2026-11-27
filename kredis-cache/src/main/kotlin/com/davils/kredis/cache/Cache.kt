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

@file:OptIn(DavilsExperimental::class)

package com.davils.kredis.cache

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kore.core.concurrency.SingleFlight
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.cache.internal.Backend
import com.davils.kredis.cache.internal.CacheTelemetry
import com.davils.kredis.core.reply.DecodeResult
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration

/**
 * A shared cache of typed values in namespaces, in Redis or in memory. Every entry lives for the lifetime it was put
 * with; [getOrLoad] loads a missing value once per key and process however many callers ask at once. A cache made
 * through [forTenant] keeps the entries of its tenant apart from every other tenant and from the root. The cache is
 * safe to use from many coroutines at once; failures of the backend are values, never exceptions, and are counted
 * for its health.
 *
 * @since 1.0.0
 */
public class Cache internal constructor(
    private val backend: Backend,
    private val telemetry: CacheTelemetry,
    private val flights: SingleFlight<String, ByteString>,
    /**
     * The name of the cache.
     *
     * @since 1.0.0
     */
    public val name: String,
    /**
     * The tenant of the entries, or `null` for the root.
     *
     * @since 1.0.0
     */
    public val tenant: Tenant?,
) : HealthIndicator {
    /**
     * Reads the value of [key].
     *
     * @param T the type of the value.
     * @param key the key.
     * @return the value, `null` when there is none or it expired, or why it could not be read.
     * @since 1.0.0
     */
    public suspend fun <T : Any> get(key: CacheKey<T>): Outcome<T?, CacheFailure> {
        val found = telemetry.observed(GET) { read(key) }
        telemetry.looked(isHit = found.getOrNull() != null)
        return found
    }

    /**
     * Writes [value] for [key], to live for [lifetime].
     *
     * @param T the type of the value.
     * @param key the key.
     * @param value the value.
     * @param lifetime how long the value lives; positive and finite.
     * @return whether it was written.
     * @since 1.0.0
     */
    public suspend fun <T : Any> put(key: CacheKey<T>, value: T, lifetime: Duration): Outcome<Unit, CacheFailure> {
        val isValid = isLasting(lifetime)
        val codec = key.namespace.codec
        val bytes = codec.encode(value).takeIf { isValid }
        return telemetry.observed(PUT) {
            bytes?.let { encoded -> backend.put(entryOf(key), encoded, lifetime) }
                ?: Outcome.Failure(CacheFailure.InvalidLifetime(lifetime))
        }
    }

    /**
     * Forgets the value of [key].
     *
     * @param key the key.
     * @return whether it was forgotten.
     * @since 1.0.0
     */
    public suspend fun invalidate(key: CacheKey<*>): Outcome<Unit, CacheFailure> =
        telemetry.observed(INVALIDATE) { backend.delete(entryOf(key)) }

    /**
     * Forgets every value of [namespace] of the tenant of this cache. In Redis it scans the keys of the namespace in
     * batches, so it takes time that grows with the keys of the database; on a cluster it reaches only the node the
     * cache talks to.
     *
     * @param namespace the namespace.
     * @return whether they were forgotten.
     * @since 1.0.0
     */
    public suspend fun invalidateAll(namespace: Namespace<*>): Outcome<Unit, CacheFailure> =
        telemetry.observed(INVALIDATE_ALL) { backend.deletePrefix("${prefix()}${namespace.name}$SEPARATOR") }

    /**
     * Reads the value of [key], or loads it with [loader], writes it for [lifetime] and returns it. Callers that ask
     * for
     * the same key at once share one load. A backend that does not answer and a stored value that does not decode do
     * not fail the call: the value is loaded instead.
     *
     * @param T the type of the value.
     * @param key the key.
     * @param lifetime how long a loaded value lives; positive and finite, or the value is loaded and not written.
     * @param loader loads the value; what it throws reaches the caller.
     * @return the value.
     * @since 1.0.0
     */
    public suspend fun <T : Any> getOrLoad(key: CacheKey<T>, lifetime: Duration, loader: suspend () -> T): T {
        val cached = telemetry.observed(GET) { read(key) }.getOrNull()
        telemetry.looked(isHit = cached != null)
        return cached ?: loaded(key, lifetime, loader)
    }

    /**
     * The same cache for the entries of [tenant].
     *
     * @param tenant the tenant.
     * @return the cache.
     * @since 1.0.0
     */
    public fun forTenant(tenant: Tenant): Cache = Cache(
        backend = backend,
        telemetry = telemetry,
        flights = flights,
        name = name,
        tenant = tenant,
    )

    /**
     * Down after ten failures of the backend in a row, degraded after three, up otherwise.
     *
     * @return the health.
     * @since 1.0.0
     */
    override suspend fun check(): Health = telemetry.health()

    override fun toString(): String = "Cache($name, ${backend.kind}, ${tenant ?: "root"})"

    private suspend fun <T : Any> loaded(key: CacheKey<T>, lifetime: Duration, loader: suspend () -> T): T {
        val codec = key.namespace.codec
        var isLeader = false
        val bytes = flights.run(entryOf(key)) {
            isLeader = true
            val encoded = codec.encode(loader())
            if (isLasting(lifetime)) telemetry.observed(PUT) { backend.put(entryOf(key), encoded, lifetime) }
            encoded
        }
        telemetry.landed(isLeader)
        val decoded = codec.decode(bytes) as? DecodeResult.Decoded
        return checkNotNull(decoded?.value) { "The codec of the namespace cannot read what it wrote" }
    }

    private suspend fun <T : Any> read(key: CacheKey<T>): Outcome<T?, CacheFailure> =
        backend.get(entryOf(key)).flatMap { bytes -> decoded(key, bytes) }

    private fun <T : Any> decoded(key: CacheKey<T>, bytes: ByteString?): Outcome<T?, CacheFailure> {
        if (bytes == null) return Outcome.Success(null)
        val decoded = key.namespace.codec.decode(bytes) as? DecodeResult.Decoded
        return decoded?.let { found -> Outcome.Success(found.value) } ?: Outcome.Failure(CacheFailure.Corrupt)
    }

    private fun entryOf(key: CacheKey<*>): String = "${prefix()}${key.namespace.name}$SEPARATOR${key.id}"

    private fun prefix(): String {
        val owner = tenant?.let { found -> "$TENANTS${found.name}$SEPARATOR" } ?: ROOT
        return "$name$SEPARATOR$owner"
    }

    private fun isLasting(lifetime: Duration): Boolean = lifetime.isPositive() && lifetime.isFinite()

    private companion object {
        private const val SEPARATOR: String = ":"
        private const val TENANTS: String = "tenants/"
        private const val ROOT: String = "root:"
        private const val GET: String = "get"
        private const val PUT: String = "put"
        private const val INVALIDATE: String = "invalidate"
        private const val INVALIDATE_ALL: String = "invalidate_all"
    }
}
