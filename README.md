# kredis

Kredis is the Redis client of [Davils](https://davils.com) for Kotlin on the JVM: its own RESP2 and RESP3 protocol
over a non-blocking socket, coroutine-native commands with typed failures, pipelines, transactions, connection pools,
replicas, client-side caching, Pub/Sub, scripts and functions, Redis Cluster and Sentinel, the JSON, search, time
series and probabilistic modules of Redis 8, a shared cache and distributed patterns such as locks, leader election,
rate limiters and work queues. It is built on [Kore](https://github.com/davils-com/kore),
[krypt](https://github.com/davils-com/krypt), [kontinuity](https://github.com/davils-com/kontinuity),
[Konnect](https://github.com/davils-com/konnect), [kollect](https://github.com/davils-com/kollect) and
[konfetti](https://github.com/davils-com/konfetti), and it is built for critical infrastructure: TLS 1.3 is on,
nothing blocks a thread, nothing is read from or written to the file system and nothing is retried that could already
have happened. It is published under the [Apache License 2.0](LICENSE).

| Module | Artifact | What it holds |
|---|---|---|
| `kredis-core` | `com.davils:kredis-core` | The client: configuration, the transport, TLS, credentials, multiplexed connections, pools, pipelines, transactions, replicas, client-side caching, failures, telemetry, logs, health, drain and the orderly shutdown |
| `kredis-commands` | `com.davils:kredis-commands` | Strings, keys, hashes, lists, sets, sorted sets, streams, bitmaps, geo, HyperLogLog, server commands and scans as flows |
| `kredis-pubsub` | `com.davils:kredis-pubsub` | Channels, patterns and shard channels as flows, resubscribed after a reconnect, and keyspace notifications |
| `kredis-scripting` | `com.davils:kredis-scripting` | Lua scripts through their digest and Redis functions |
| `kredis-cluster` | `com.davils:kredis-cluster` | Redis Cluster: slot routing, redirects, topology, pipelines and transactions per slot, sharded Pub/Sub and replica reads |
| `kredis-sentinel` | `com.davils:kredis-sentinel` | Redis Sentinel: discovery of the primary, failover and replica reads |
| `kredis-search` | `com.davils:kredis-search` | Indexes, queries, aggregations and cursors of the search of Redis |
| `kredis-timeseries` | `com.davils:kredis-timeseries` | Series, samples, ranges, compaction rules and label filters |
| `kredis-probabilistic` | `com.davils:kredis-probabilistic` | Bloom and cuckoo filters, count-min sketches, top-k and t-digest |
| `kredis-serialization` | `com.davils:kredis-serialization` | Codecs from kotlinx-serialization for JSON, CBOR and ProtoBuf within limits, and the JSON documents of Redis |
| `kredis-cache` | `com.davils:kredis-cache` | A shared cache with namespaces, tenants, single-flight loading, invalidation and a near cache through client tracking |
| `kredis-patterns` | `com.davils:kredis-patterns` | Locks with fencing tokens, leader election, rate limiters, an idempotency store and a work queue on streams |
| `kredis-environment` | `com.davils:kredis-environment` | A client described from the `REDIS_*` variables through the environment of Knot |
| `kredis-bom` | `com.davils:kredis-bom` | The bill of materials of every module |

Every module requires JDK 25 and Kotlin 2.4 or newer, and Redis 8 or newer on the server.

## Installation

Kredis is published to the Davils repository, not to Maven Central. Declare it for the `com.davils` group only:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://repo.davils.com/releases") }
            filter { includeGroupAndSubgroups("com.davils") }
        }
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts
dependencies {
    implementation(platform("com.davils:kredis-bom:2.0.1"))
    implementation("com.davils:kredis-core")
    implementation("com.davils:kredis-commands")
}
```

## A client

A client is described once and connects lazily. TLS needs a client `TlsContext` of krypt, which also holds the trust
anchors; Kredis never reads the trust store of the JDK or a file. Every coroutine of the client runs in the scope and
on the dispatcher it is given.

```kotlin
val client = redis(scope, Dispatchers.IO) {
    name = "billing"
    endpoint {
        host = "cache.internal"
        port = Port(6380)
        database = 2
    }
    tls { context = clientContext }
    credentials("billing", SecretText.of(password))
}
```

A password over a connection without TLS is refused unless `isPlaintextCredentialsAllowed` is set, and turning TLS off
needs `tls { isDisabled = true }`. Credentials can also come from a `CredentialsProvider`; with `reauthentication` set,
long-lived connections authenticate again with the rotated secret.

### Post-quantum key exchange

krypt 2 offers only hybrid groups with ML-KEM for the key exchange, so a connection recorded today stays closed to an
attacker with a quantum computer later. A server without such a group refuses the handshake. Redis has no setting of
its own for the groups and takes them from its OpenSSL, which offers `X25519MLKEM768` by default since 3.5. For an
older server there are two ways, and Kredis takes neither on its own:

- Update the OpenSSL of the server or extend `Groups` in its configuration. This is the better way.
- Name classical groups in the `TlsContext` of the application, which gives up that protection for every server that
  picks one of them:

```kotlin
val configuration = tls(TlsRole.Client, crypto) {
    trust { anchors = listOf(anchor) }
    namedGroups = listOf(NamedGroup.X25519MlKem768, NamedGroup.X25519, NamedGroup.Secp256r1)
}
val clientContext = TlsContext(configuration)
```

## Commands

A command is a value: an array of bulk strings with a decoder and a safety. Running it returns an `Outcome` instead of
throwing; a failure is a `ClientFailure`, classified as transient, uncertain or permanent.

```kotlin
val stored = client.execute(Strings.set(Key.of("order:42"), Value.of(json), lifetime = Expiry.In(10.minutes)))
when (val found = client.execute(Strings.get(Key.of("order:42")))) {
    is Outcome.Success -> found.value?.let(::render)
    is Outcome.Failure -> report(found.failure)
}
```

Every command declares whether it is read-only, idempotent or unsafe. The resilience policies of kontinuity retry a
read-only or idempotent command after a transient failure, but an unsafe command only when it provably never reached
the server. Scans are cold flows that page with their cursor.

A blocking command, such as `BLPOP`, runs on a connection of its own for as long as it waits; commands that every new
connection must send after its handshake, such as `CLIENT NO-EVICT`, are declared once:

```kotlin
val job = client.block(Lists.blockingPop(listOf(Key.of("jobs")), ListEnd.Left, timeout = 30.seconds))

val client = redis(scope, Dispatchers.IO) {
    connection { setup(command("CLIENT", Decoders.ok, subcommand = "NO-EVICT") { token("ON") }) }
}
```

When no server can serve a call, because a sentinel knows no primary or a slot of the cluster has none, it fails with
`ClientFailure.Unavailable`, which is safe to retry.

## Pipelines and transactions

```kotlin
val counts = client.pipeline {
    keys.map { key -> queue(Strings.increment(key)) }
}

val result = client.transaction {
    when (val watched = watch(listOf(balance))) {
        is Outcome.Failure -> TransactionResult.Failed(watched.failure)
        is Outcome.Success -> commit { queue(Strings.increment(balance, by = -amount)) }
    }
}
```

A pipeline writes every command at once and reads the replies in order. A transaction runs on an exclusive
connection: `WATCH`, then `MULTI` and `EXEC`, and ends `Committed`, `Aborted` when a watched key changed, or `Failed`.

## Replicas and client-side caching

```kotlin
val client = redis(scope, Dispatchers.IO) {
    endpoint { host = "cache-primary.internal" }
    tls { context = clientContext }
    replicas {
        replica("cache-replica-1.internal")
        readFrom = ReadFrom.PreferReplica
    }
    tracking { isEnabled = true }
}
```

Read-only commands go to a replica that reports itself as one through `ROLE`. With tracking, the server reports changed
keys over RESP3, which the near cache of `kredis-cache` uses.

## Cluster and Sentinel

```kotlin
val cluster = cluster(scope, Dispatchers.IO) {
    seed("cache-0.internal")
    seed("cache-1.internal")
    node {
        tls { context = clientContext }
        credentials("billing", SecretText.of(password))
    }
    readFrom = ReadFrom.PreferReplica
    addressMap { from("node-1", Port(6379)).to("cache-1.internal", Port(6379)) }
}
cluster.execute(Strings.set(Key.of("{order:42}:state"), Value.of("paid")))
cluster.transaction(Key.of("{order:42}")) { commit { queue(Strings.increment(Key.of("{order:42}:version"))) } }

val sentinel = sentinel(scope, Dispatchers.IO) {
    master = "billing"
    sentinel("sentinel-0.internal")
    sentinel("sentinel-1.internal")
    node { tls { context = clientContext } }
    sentinelNode { tls { context = clientContext } }
}
```

A cluster reads its topology through `CLUSTER SHARDS`, routes every command by the hash slot of its keys and follows
`MOVED` and `ASK` only to nodes of the known topology or of the address map, at most a capped number of times.
Pipelines are split per node, and transactions and exclusive scopes are pinned to the slot of a key. A sentinel finds
the primary through the sentinels, follows `+switch-master` and retries a write the old primary refused as a replica
once. Both read from replicas when asked and refuse a command whose keys span slots; a `SCAN` without keys is refused
on a cluster, because its cursor belongs to one node, and `eachPrimary { }` walks every primary with its own cursor.

## Pub/Sub

```kotlin
val messages = pubSub(client, scope)
messages.subscribe(listOf(Key.of("orders"))).collect { message -> handle(message) }
client.execute(Publishing.publish(Key.of("orders"), Value.of(payload)))
```

All subscriptions share one connection of their own, over RESP3 or RESP2, which is opened again after a backoff and
subscribes every topic again. Every subscriber has a bounded buffer; one that falls behind loses messages as configured
instead of stalling the others. A topic the server refuses, for example by its ACL, ends only the flows that asked
for it, with `SubscriptionRefusedException`, while the connection and every other subscription keep running.

## Scripts and functions

```kotlin
val release = Script(source = RELEASE_LUA, decoder = Decoders.integer)
client.evaluate(release, keys = listOf(lock), arguments = listOf(token))
```

A script runs by its SHA-1 digest and once more from its source when the server answers `NOSCRIPT`. Functions are
loaded, listed, dumped and restored, and called with `FCALL`.

## Serialization and JSON documents

```kotlin
val codec = Serialized.json<Order>()
val documents = JsonDocuments()
client.execute(documents.set(Key.of("order:42"), order))
```

Every codec refuses bytes past its size limit and JSON nested past its depth limit before it decodes them.

## The shared cache

```kotlin
val cache = cache(client, scope) {
    name = "billing"
    nearCache { isEnabled = true }
}
val orders = Namespace.of("orders", Serialized.json<Order>())
val order = cache.forTenant(Tenant.parse("acme")).getOrLoad(orders.key("42"), 10.minutes) { repository.load(42) }
when (order) {
    is Outcome.Success -> render(order.value)
    is Outcome.Failure -> report(order.failure)
}
```

Callers that ask for the same missing value at once share one load, and a `put` or an invalidation during the load
wins over its write-back; a codec that fails answers `CacheFailure.Corrupt` or `CacheFailure.Unencodable`. A namespace is invalidated by scanning its escaped
prefix; the near cache keeps hot values in memory and forgets them when the server reports a change or a connection
breaks. `memoryCache {}` runs the same API without Redis.

## Distributed patterns

```kotlin
val locks = locks(client)
locks.withLock("invoice:42", wait = 5.seconds) { lease -> issue(invoice, fence = lease.fence) }

val leadership = locks.leader("scheduler", scope).getOrNull()

val limiter = rateLimiter(client, RateLimit.TokenBucket(permits = 100, period = 1.minutes))
val isAllowed = limiter.acquire("tenant:acme").getOrNull() is RateDecision.Allowed

val jobs = queue(client, Serialized.json<Job>()) {
    name = "jobs"
    consumer = "worker-1"
}
jobs.consume().collect { delivery ->
    run(delivery.value)
    jobs.acknowledge(delivery)
}
```

A lock carries a fencing token that grows with every grant and is renewed by a watchdog in the caller's scope, which
gives the lease up before it could run out unconfirmed. A leader election runs on these locks as a `StateFlow`. The
rate limiters run as Lua scripts and also serve as a stage of kontinuity. The idempotency store claims a key for one
owner and replays a stored result. The work queue runs on a stream with a consumer group, delivers a message again
once its visibility timeout ran out and moves it to a dead letter stream after too many deliveries.

## Configuration from the environment

```kotlin
val client = redis(scope, Dispatchers.IO) {
    environment()
    tls { context = clientContext }
}
```

`environment()` of `kredis-environment` reads `REDIS_URL` or `REDIS_HOST`, `REDIS_PORT`, `REDIS_DATABASE`,
`REDIS_USERNAME`, `REDIS_PASSWORD`, `REDIS_PROTOCOL` and `REDIS_CLIENT_NAME`; no variable names a file.

## Orderly shutdown

Clients, subscriptions and consumers take part in the shutdown of [Knot](https://github.com/davils-com/knot):

```kotlin
shutdown(scope) {
    redis(client)
    redis(cluster)
    redis(messages)
    consumer(worker)
}
```

The shutdown lets the calls of a client, a cluster or a sentinel finish, then closes a Pub/Sub and stops the coroutine
of a queue consumer, and closes the clients last. Each function is in the package of what it closes:
`com.davils.kredis.core`, `com.davils.kredis.cluster`, `com.davils.kredis.sentinel` or `com.davils.kredis.pubsub`.

## Logs and unexpected failures

```kotlin
val client = redis(scope, Dispatchers.IO) {
    tls { context = clientContext }
    logger = applicationLogger
    failures = failureHandler
}
```

`logger` takes a `Logger` of `com.davils:kore-kheck`, the logging API of Kore that
[kheck](https://github.com/davils-com/kheck) implements. The default, `Logger.None`, writes nothing. The logs need no
event bus, and a logger that throws never breaks Kredis.

| Child logger | Set in the builder of | Writes |
|---|---|---|
| `kredis.client` | a client | Connections opened, refused and broken, reauthentication, replicas, orphaned replies and the close |
| `kredis.pubsub` | a Pub/Sub | Active subscriptions, failures of their connection, an unsupported server and the close |
| `kredis.cluster` | a cluster | Refreshes of the topology, moved slots, refused and exhausted redirects and the close |
| `kredis.sentinel` | a client of a sentinel | The followed primary, failovers, unresolved primaries and the close |
| `kredis.patterns` | locks, the idempotency store and a queue | Lost leases, leadership, results that could not be stored, interrupted consumers and dead letters |

`failures` takes a `FailureHandler` of `com.davils:knot-failure`. It receives what the background work throws
unexpectedly, such as a heartbeat, the reader of a connection, a discovery or a consumer. A client, a Pub/Sub, a
cluster, a client of a sentinel and a queue take one. An expected failure stays an `Outcome` and never goes there. The
handler gets the exception as it was thrown, while the log names only its class. The application closes the handler.

The clients a cluster or a client of a sentinel opens to its nodes use its logger and its handler, unless `node { }`
or `sentinelNode { }` sets others.

## Telemetry

Kredis publishes events through konfetti, records meters named `kredis.*` and spans with the database
conventions of OpenTelemetry through kollect, and reports health that an idle client never degrades. No event, span,
meter, log record or message carries a key, a value or a secret unless the diagnostics are switched on. Clients that
share a registry need a `name` of their own, because the name tells their series apart.

## Security

Kredis treats everything the network answers as hostile: every reply is parsed within limits, redirects go only to
known nodes and every glob pattern built from input is escaped. See [SECURITY.md](SECURITY.md) for the threat model.

## License

Copyright 2026 Davils. Licensed under the Apache License, Version 2.0.
