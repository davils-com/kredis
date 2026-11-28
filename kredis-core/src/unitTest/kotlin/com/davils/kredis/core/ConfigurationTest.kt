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

package com.davils.kredis.core

import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.testEventBus
import com.davils.konnect.core.port.Port
import com.davils.kontinuity.bulkhead.bulkheadConfig
import com.davils.kontinuity.circuitbreaker.circuitBreakerConfig
import com.davils.kontinuity.ratelimiter.rateLimiterConfig
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.connection.ConnectionBuilder
import com.davils.kredis.core.connection.HeartbeatBuilder
import com.davils.kredis.core.credentials.Credentials
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.kredis.core.fixture.RecordingTracer
import com.davils.kredis.core.pool.HealthCheck
import com.davils.kredis.core.pool.PoolBuilder
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.resilience.ResilienceBuilder
import com.davils.kredis.core.tracking.TrackingMode
import com.davils.kredis.fixture.pki.TestPki
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsRole
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val HIDDEN: String = "never-shown"
private const val MAX_ATTEMPTS: Int = 10
private const val MIN_LINE: Int = 64
private const val TLS_CONTEXT: String = "tls.context"
private const val TRACKING_PREFIXES: String = "tracking.prefixes"
private const val CLIENT: String = "CLIENT"

private fun ClientBuilder.plain() {
    tls { isDisabled = true }
}

private fun refusalsOf(configure: ClientBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = ClientBuilder()
    builder.configure()
    val report = builder.validate()
    return report.errors.map { violation -> violation.path.toString() to violation.code }
}

private fun built(configure: ClientBuilder.() -> Unit): ClientConfiguration {
    val builder = ClientBuilder()
    builder.configure()
    return builder.build()
}

private fun warningsOf(configure: ClientBuilder.() -> Unit): List<ViolationCode> {
    val builder = ClientBuilder()
    builder.configure()
    return builder.validate().warnings.map { violation -> violation.code }
}

@OptIn(DavilsInternal::class)
class ConfigurationTest : FunSpec({
    context("a client") {
        test("needs only TLS to be described") {
            val pki = TestPki.shared()
            val builder = ClientBuilder()
            builder.tls { context = pki.context() }
            val configuration = builder.build()
            configuration.name shouldBe ClientBuilder.DEFAULT_NAME
            configuration.protocol shouldBe Protocol.Resp3
            configuration.endpoint.address.toString() shouldBe "localhost:6379"
            configuration.tls.isEnabled shouldBe true
            configuration.toString() shouldNotContain HIDDEN
        }

        test("refuses to run without TLS unless TLS is switched off") {
            refusalsOf {} shouldContain ("tls" to ViolationCodes.TLS_REQUIRED)
            refusalsOf { tls {} } shouldContain (TLS_CONTEXT to ViolationCodes.TLS_REQUIRED)
            refusalsOf { plain() }.shouldBeEmpty()
            warningsOf { plain() } shouldContain ViolationCodes.TLS_DISABLED
        }

        test("refuses a TLS context that trusts the JDK, serves or is set while TLS is off") {
            val pki = TestPki.shared()
            val system = pki.context(isSystemIncluded = true)
            refusalsOf { tls { context = system } } shouldContain (TLS_CONTEXT to ViolationCodes.SYSTEM_TRUST)
            val server = pki.context(identity = pki.client("server"), role = TlsRole.Server)
            refusalsOf { tls { context = server } } shouldContain (TLS_CONTEXT to ViolationCodes.TLS_MISMATCH)
            refusalsOf {
                tls {
                    isDisabled = true
                    context = pki.context()
                }
            } shouldContain (TLS_CONTEXT to ViolationCodes.TLS_MISMATCH)
            refusalsOf {
                tls {
                    context = pki.context()
                    serverName = "10.0.0.1"
                }
            } shouldContain ("tls.serverName" to ViolationCodes.TLS_MISMATCH)
        }

        test("refuses a TLS context that does not verify the name of the server") {
            val pki = TestPki.shared()
            val unverified = pki.context { isHostnameVerified = false }
            refusalsOf { tls { context = unverified } } shouldContain (TLS_CONTEXT to ViolationCodes.TLS_UNVERIFIED)
            refusalsOf { tls { context = pki.context() } }.shouldBeEmpty()
        }

        test("refuses a TLS context that offers TLS 1.2") {
            val pki = TestPki.shared()
            val outdated = pki.context { isTls12Enabled = true }
            refusalsOf { tls { context = outdated } } shouldContain (TLS_CONTEXT to ViolationCodes.TLS_OUTDATED)
        }

        test("refuses a TLS context that names the server itself") {
            val pki = TestPki.shared()
            val named = pki.context { serverName = "elsewhere.example" }
            refusalsOf { tls { context = named } } shouldContain (TLS_CONTEXT to ViolationCodes.TLS_MISMATCH)
            refusalsOf {
                tls {
                    context = pki.context()
                    serverName = "elsewhere.example"
                }
            }.shouldBeEmpty()
        }

        test("refuses credentials without TLS unless they are allowed") {
            val password = SecretText.of(HIDDEN)
            refusalsOf {
                plain()
                credentials("user", password)
            } shouldContain ("credentials" to ViolationCodes.PLAINTEXT_CREDENTIALS)
            refusalsOf {
                plain()
                credentials("user", password)
                isPlaintextCredentialsAllowed = true
            }.shouldBeEmpty()
        }

        test("checks its name, its reauthentication and its tracking") {
            refusalsOf {
                plain()
                name = "Not A Name"
            } shouldContain ("name" to ViolationCodes.INVALID_NAME)
            refusalsOf {
                plain()
                name = "a".repeat(Limits.MAX_NAME_LENGTH + 1)
            } shouldContain ("name" to ViolationCodes.INVALID_NAME)
            refusalsOf {
                plain()
                reauthentication = Duration.ZERO
            } shouldContain ("reauthentication" to ViolationCodes.INVALID_DURATION)
            refusalsOf {
                plain()
                protocol = Protocol.Resp2
                tracking { isEnabled = true }
            } shouldContain ("tracking" to ViolationCodes.PROTOCOL_REQUIRED)
        }
    }

    context("the endpoint") {
        test("checks the host, the port and the database") {
            refusalsOf {
                plain()
                endpoint {
                    host = "a b"
                    port = Port.MIN
                    database = -1
                }
            } shouldBe listOf(
                "endpoint.host" to ViolationCodes.INVALID_HOST,
                "endpoint.port" to ViolationCodes.INVALID_HOST,
                "endpoint.database" to ViolationCodes.INVALID_DATABASE,
            )
            refusalsOf {
                plain()
                endpoint { database = Limits.MAX_DATABASE + 1 }
            } shouldContain ("endpoint.database" to ViolationCodes.INVALID_DATABASE)
            refusalsOf {
                plain()
                endpoint { database = Limits.MAX_DATABASE }
            }.shouldBeEmpty()
        }
    }

    context("the connections") {
        test("check every limit at its bound and one past it") {
            refusalsOf {
                plain()
                connection {
                    connectTimeout = Duration.ZERO
                    commandTimeout = Duration.INFINITE
                    multiplexing = Limits.MAX_MULTIPLEXING + 1
                    pushCapacity = 0
                    pushBufferBytes = Limits.MAX_PUSH_BUFFER_BYTES + 1
                    clientName = "has space"
                    heartbeat {
                        interval = Duration.ZERO
                        timeout = (-1).seconds
                    }
                }
            } shouldContainExactlyInAnyOrder listOf(
                "connection.connectTimeout" to ViolationCodes.INVALID_DURATION,
                "connection.commandTimeout" to ViolationCodes.INVALID_DURATION,
                "connection.multiplexing" to ViolationCodes.INVALID_SIZE,
                "connection.pushCapacity" to ViolationCodes.INVALID_SIZE,
                "connection.pushBufferBytes" to ViolationCodes.INVALID_SIZE,
                "connection.clientName" to ViolationCodes.INVALID_NAME,
                "connection.heartbeat.interval" to ViolationCodes.INVALID_DURATION,
                "connection.heartbeat.timeout" to ViolationCodes.INVALID_DURATION,
            )
            refusalsOf {
                plain()
                connection {
                    multiplexing = Limits.MAX_MULTIPLEXING
                    pushCapacity = Limits.MAX_PUSH_CAPACITY
                    pushBufferBytes = Limits.MAX_PUSH_BUFFER_BYTES
                    clientName = "a".repeat(Limits.MAX_CLIENT_NAME_LENGTH)
                }
            }.shouldBeEmpty()
        }
    }

    context("the setup of the connections") {
        test("refuses every command Kredis sends itself or cannot follow") {
            val refused = listOf(
                command("HELLO", Decoders.ok),
                command("auth", Decoders.ok),
                command("SELECT", Decoders.ok),
                command(CLIENT, Decoders.ok, subcommand = "TRACKING"),
                command(CLIENT, Decoders.ok, subcommand = "setname"),
                command(CLIENT, Decoders.ok),
                command("SUBSCRIBE", Decoders.ok),
                command("SSUBSCRIBE", Decoders.ok),
                command("MULTI", Decoders.ok),
                command("WATCH", Decoders.ok),
                command("MONITOR", Decoders.ok),
                command("RESET", Decoders.ok),
                command("QUIT", Decoders.ok),
                command("ASKING", Decoders.ok),
                command("BLPOP", Decoders.ok),
                command("XREAD", Decoders.ok) { token("BLOCK") },
            )
            refusalsOf {
                plain()
                connection { refused.forEach(::setup) }
            } shouldBe refused.indices.map { index -> "connection.setup[$index]" to ViolationCodes.INVALID_SETUP }
        }

        test("takes commands that change the state of a connection in a way Kredis follows") {
            val noEvict = command(
                name = CLIENT,
                decoder = Decoders.ok,
                safety = Safety.Idempotent,
                subcommand = "NO-EVICT",
            ) { token("ON") }
            refusalsOf {
                plain()
                connection {
                    setup(command("READONLY", Decoders.ok, Safety.Idempotent))
                    setup(noEvict)
                }
            }.shouldBeEmpty()
        }

        test("holds at most the limit of commands, together with the ones a module adds") {
            val readOnly = command("READONLY", Decoders.ok, Safety.Idempotent)
            refusalsOf {
                plain()
                connection { repeat(Limits.MAX_SETUP_COMMANDS) { setup(readOnly) } }
            }.shouldBeEmpty()
            refusalsOf {
                plain()
                connection { repeat(Limits.MAX_SETUP_COMMANDS + 1) { setup(readOnly) } }
            } shouldBe listOf("connection.setup" to ViolationCodes.INVALID_SIZE)
            refusalsOf {
                plain()
                connection { repeat(Limits.MAX_SETUP_COMMANDS) { setup(readOnly) } }
                setup(readOnly)
                setup(command("QUIT", Decoders.ok))
            } shouldBe listOf("setup" to ViolationCodes.INVALID_SIZE, "setup[1]" to ViolationCodes.INVALID_SETUP)
        }
    }

    context("the pool") {
        test("checks its sizes and durations") {
            refusalsOf {
                plain()
                pool {
                    maxSize = 0
                    minIdle = 1
                    borrowTimeout = Duration.ZERO
                    maxAge = Duration.ZERO
                    maxIdle = Duration.ZERO
                    healthCheck = HealthCheck.Always
                    healthCheckAfter = Duration.ZERO
                    evictionInterval = Duration.ZERO
                }
            } shouldBe listOf(
                "pool.maxSize" to ViolationCodes.INVALID_SIZE,
                "pool.borrowTimeout" to ViolationCodes.INVALID_DURATION,
                "pool.maxAge" to ViolationCodes.INVALID_DURATION,
                "pool.maxIdle" to ViolationCodes.INVALID_DURATION,
                "pool.healthCheckAfter" to ViolationCodes.INVALID_DURATION,
                "pool.evictionInterval" to ViolationCodes.INVALID_DURATION,
                "pool.minIdle" to ViolationCodes.INVALID_SIZE,
            )
        }
    }

    context("the idle minimum of the pool") {
        test("lies between zero and the size of the pool") {
            refusalsOf {
                plain()
                pool { minIdle = -1 }
            } shouldBe listOf("pool.minIdle" to ViolationCodes.INVALID_SIZE)
            refusalsOf {
                plain()
                pool {
                    maxSize = 2
                    minIdle = 2
                }
            }.shouldBeEmpty()
        }
    }

    context("the name a connection announces") {
        test("is 1 to 128 printable ASCII characters without spaces") {
            val tooLong = "a".repeat(Limits.MAX_CLIENT_NAME_LENGTH + 1)
            listOf("", tooLong, "café", "tab\u0009", "del\u007f").forEach { name ->
                refusalsOf {
                    plain()
                    connection { clientName = name }
                } shouldBe listOf("connection.clientName" to ViolationCodes.INVALID_NAME)
            }
            refusalsOf {
                plain()
                connection { clientName = "!~orders-1" }
            }.shouldBeEmpty()
        }
    }

    context("the resilience") {
        test("takes kontinuity configurations and checks its attempts") {
            val builder = ClientBuilder()
            builder.plain()
            builder.resilience {
                attempts = MAX_ATTEMPTS
                isUncertainRetried = true
                circuitBreaker = circuitBreakerConfig {}
                connectCircuitBreaker = circuitBreakerConfig {}
                bulkhead = bulkheadConfig {}
                rateLimiter = rateLimiterConfig {}
            }
            val resilience = builder.build().resilience
            resilience.attempts shouldBe MAX_ATTEMPTS
            resilience.toString() shouldBe "ResilienceConfiguration(attempts=$MAX_ATTEMPTS, isUncertainRetried=true, " +
                "circuitBreaker=true, bulkhead=true, rateLimiter=true)"
            refusalsOf {
                plain()
                resilience { attempts = MAX_ATTEMPTS + 1 }
            } shouldContain ("resilience.attempts" to ViolationCodes.INVALID_SIZE)
        }
    }

    context("the limits of a reply") {
        test("are bound by the hard limits") {
            refusalsOf {
                plain()
                limits {
                    maxBulkLength = Limits.MAX_BULK_LENGTH + 1
                    maxAggregateSize = 0
                    maxDepth = Limits.MAX_DEPTH + 1
                    maxLineLength = MIN_LINE - 1
                    maxElements = 0
                    maxReplyBytes = MIN_LINE - 2L
                }
            } shouldBe listOf(
                "limits.maxBulkLength" to ViolationCodes.INVALID_SIZE,
                "limits.maxAggregateSize" to ViolationCodes.INVALID_SIZE,
                "limits.maxDepth" to ViolationCodes.INVALID_SIZE,
                "limits.maxLineLength" to ViolationCodes.INVALID_SIZE,
                "limits.maxElements" to ViolationCodes.INVALID_SIZE,
                "limits.maxReplyBytes" to ViolationCodes.INVALID_SIZE,
            )
        }
    }

    context("the replicas") {
        test("check their hosts, their count and that they are not the primary") {
            refusalsOf {
                plain()
                replicas {
                    replica("a b")
                    replica("b", Port.MIN)
                }
            } shouldBe listOf(
                "replicas.replicas[0]" to ViolationCodes.INVALID_HOST,
                "replicas.replicas[1]" to ViolationCodes.INVALID_HOST,
            )
            refusalsOf {
                plain()
                replicas { repeat(Limits.MAX_REPLICAS + 1) { index -> replica("r$index") } }
            } shouldContain ("replicas.replicas" to ViolationCodes.INVALID_SIZE)
            refusalsOf {
                plain()
                replicas {
                    replica("r")
                    replica("r")
                }
            } shouldContain ("replicas.replicas" to ViolationCodes.DUPLICATE_ADDRESS)
            refusalsOf {
                plain()
                replicas { replica("localhost") }
            } shouldContain ("replicas" to ViolationCodes.DUPLICATE_ADDRESS)
            refusalsOf {
                plain()
                replicas { readFrom = ReadFrom.Replica }
            } shouldContain ("replicas.readFrom" to ViolationCodes.INVALID_SIZE)
        }
    }

    context("the tracking") {
        test("checks its prefixes") {
            refusalsOf {
                plain()
                tracking {
                    isEnabled = true
                    prefix("a".encodeToByteString())
                }
            } shouldContain (TRACKING_PREFIXES to ViolationCodes.INVALID_PREFIX)
            refusalsOf {
                plain()
                tracking {
                    isEnabled = true
                    mode = TrackingMode.Broadcast
                    prefix("user:".encodeToByteString())
                    prefix("user:1".encodeToByteString())
                    prefix(ByteString())
                }
            } shouldContain (TRACKING_PREFIXES to ViolationCodes.INVALID_PREFIX)
            refusalsOf {
                plain()
                tracking {
                    mode = TrackingMode.Broadcast
                    repeat(Limits.MAX_TRACKING_PREFIXES + 1) { index -> prefix("p$index:".encodeToByteString()) }
                }
            } shouldContain (TRACKING_PREFIXES to ViolationCodes.INVALID_SIZE)
        }
    }

    context("the telemetry") {
        test("warns when diagnostics may show arguments") {
            warningsOf {
                plain()
                telemetry { isDiagnosticsEnabled = true }
            } shouldContain ViolationCodes.DIAGNOSTICS_ENABLED
        }
    }

    context("building") {
        test("throws every error at once and seals the builder") {
            val builder = ClientBuilder()
            builder.name = "Bad Name"
            shouldThrow<ValidationException> { builder.build() }
            shouldThrow<IllegalStateException> { builder.name = "other" }
        }

        test("refuses a block that is configured twice") {
            val paths = refusalsOf {
                plain()
                telemetry { isDiagnosticsEnabled = false }
                telemetry { isDiagnosticsEnabled = true }
                limits { maxDepth = 2 }
                limits { maxDepth = 3 }
            }.map { (path, _) -> path }
            paths shouldContain "telemetry"
            paths shouldContain "limits"
        }

        test("applies the documented defaults") {
            val configuration = built { plain() }
            val connection = configuration.connection
            connection.connectTimeout shouldBe ConnectionBuilder.DEFAULT_CONNECT_TIMEOUT
            connection.commandTimeout shouldBe ConnectionBuilder.DEFAULT_COMMAND_TIMEOUT
            connection.heartbeat.timeout shouldBe HeartbeatBuilder.DEFAULT_TIMEOUT
            val pool = configuration.pool
            pool.borrowTimeout shouldBe PoolBuilder.DEFAULT_BORROW_TIMEOUT
            pool.maxAge shouldBe PoolBuilder.DEFAULT_MAX_AGE
            pool.maxIdle shouldBe PoolBuilder.DEFAULT_MAX_IDLE
            pool.healthCheckAfter shouldBe PoolBuilder.DEFAULT_HEALTH_CHECK_AFTER
            pool.evictionInterval shouldBe PoolBuilder.DEFAULT_EVICTION_INTERVAL
            configuration.resilience.backoff shouldBe ResilienceBuilder.DEFAULT_BACKOFF
            listOf(
                ConnectionBuilder.DEFAULT_CONNECT_TIMEOUT,
                ConnectionBuilder.DEFAULT_COMMAND_TIMEOUT,
                HeartbeatBuilder.DEFAULT_TIMEOUT,
                PoolBuilder.DEFAULT_BORROW_TIMEOUT,
                PoolBuilder.DEFAULT_MAX_AGE,
                PoolBuilder.DEFAULT_MAX_IDLE,
                PoolBuilder.DEFAULT_HEALTH_CHECK_AFTER,
                PoolBuilder.DEFAULT_EVICTION_INTERVAL,
            ) shouldBe listOf(10.seconds, 5.seconds, 5.seconds, 5.seconds, 30.minutes, 5.minutes, 30.seconds, 1.minutes)
        }

        test("takes the socket options, the channel group and the tracer it is given") {
            val tracer = RecordingTracer()
            val configuration = built {
                plain()
                connection {
                    isTcpNoDelay = false
                    isKeepAlive = false
                    channelGroup = null
                }
                telemetry { this.tracer = tracer }
            }
            configuration.connection.isTcpNoDelay shouldBe false
            configuration.connection.isKeepAlive shouldBe false
            configuration.connection.channelGroup shouldBe null
            configuration.telemetry.tracer shouldBe tracer
        }

        test("describes itself without secrets").config(coroutineTestScope = true) {
            val pki = TestPki.shared()
            val configuration = built {
                tls {
                    context = pki.context()
                    serverName = "cache.example"
                }
                credentials("app", SecretText.of(HIDDEN))
                replicas { replica("replica-1") }
                tracking {
                    mode = TrackingMode.Broadcast
                    prefix("p:".encodeToByteString())
                }
                telemetry {
                    meters = meterRegistry()
                    events = testEventBus(backgroundScope)
                }
            }
            configuration.toString() shouldBe "ClientConfiguration(name=redis, endpoint=localhost:6379/0, tls=true, " +
                "protocol=Resp3, credentials=true, replicas=1)"
            configuration.toString() shouldNotContain HIDDEN
            configuration.tls.toString() shouldBe "TlsConfiguration(isEnabled=true, serverName=cache.example)"
            configuration.telemetry.toString() shouldBe
                "TelemetryConfiguration(meters=true, events=true, isDiagnosticsEnabled=false)"
            configuration.replicas.toString() shouldBe "ReplicasConfiguration(readFrom=Primary, replicas=1)"
            configuration.tracking.toString() shouldBe
                "TrackingConfiguration(isEnabled=false, mode=Broadcast, isNoLoop=false, prefixes=1)"
            val plain = built { plain() }
            plain.toString() shouldBe "ClientConfiguration(name=redis, endpoint=localhost:6379/0, tls=false, " +
                "protocol=Resp3, credentials=false, replicas=0)"
            plain.tls.toString() shouldBe "TlsConfiguration(isEnabled=false, serverName=host)"
            plain.telemetry.toString() shouldBe
                "TelemetryConfiguration(meters=false, events=false, isDiagnosticsEnabled=false)"
            plain.resilience.toString() shouldBe "ResilienceConfiguration(attempts=3, isUncertainRetried=false, " +
                "circuitBreaker=false, bulkhead=false, rateLimiter=false)"
            plain.connection.toString() shouldBe "ConnectionConfiguration(connectTimeout=10s, commandTimeout=5s, " +
                "multiplexing=1, setup=0, heartbeat=Heartbeat(isEnabled=true, interval=10s, timeout=5s))"
            plain.pool.toString() shouldBe "PoolConfiguration(maxSize=8, minIdle=0, borrowTimeout=5s, maxAge=30m, " +
                "maxIdle=5m, healthCheck=WhenIdle)"
            plain.limits.toString() shouldBe "ReplyLimits(maxBulkLength=536870912, maxAggregateSize=1048576, " +
                "maxElements=8388608, maxReplyBytes=536870912, maxDepth=32, maxLineLength=65536)"
        }

        test("keeps credentials secret") {
            val credentials = Credentials("user", SecretText.of(HIDDEN))
            credentials.toString() shouldNotContain HIDDEN
            CredentialsProvider.of(credentials).credentials() shouldBe credentials
            Credentials(null, SecretText.of(HIDDEN)).toString() shouldBe "Credentials(username=default)"
        }
    }
})
