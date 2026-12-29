# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 2.0.1 - 2026-12-29

### Changed

- **Kredis builds on Kore 3.5.0, konfetti 2.1.2, kollect 3.1.0, kontinuity 3.1.0, knot 4.0.1, konnect 2.3.0,
  krypt 2.1.1, Kreate 5.12.2 and the pipeline of kotlin-workflow 2.2.0.** The API of Kredis is unchanged.
- The integration tests run against Redis 8.12.2. That version repeats members of a sorted set in a `ZSCAN` far more
  often than earlier ones, which Redis allows: an element of `Scans` may be emitted more than once, as documented.
- A build of main and a release no longer wait for a macOS runner. develop still runs the unit tests on macOS when a
  runner is free.

### Fixed

- **The gauge of the connections works for several clients on one registry.** It was read through a callback of which
  kollect keeps the first per name, so the second client of a process had no gauge and a closed one was read on. A
  client now writes its gauge itself every five seconds and removes it when it closes or its scope is cancelled. Clients
  of one registry need names of their own.

## 2.0.0 - 2026-12-23

### Added

- **Every client logs.** `logger` in the builders of a client, a cluster, a client of a sentinel, a Pub/Sub, locks, the
  idempotency store and a queue takes a `Logger` of `com.davils:kore-kheck`, `Logger.None` by default. The records go to
  the child loggers `kredis.client`, `kredis.cluster`, `kredis.sentinel`, `kredis.pubsub` and `kredis.patterns`, need no
  event bus and carry no key, value, payload, channel name or text of the server. A logger that throws never breaks
  Kredis.
- **Unexpected failures of the background work are reported.** `failures` in the builders of a client, a cluster, a
  client of a sentinel, a Pub/Sub and a queue takes a `FailureHandler` of `com.davils:knot-failure`. It receives,
  besides the log, what eviction, heartbeats, probes of the replicas, reauthentication, the reader, the loop of the
  subscriptions, the discovery and a consumer throw, with a `FailureOrigin.Component` such as
  `redis-client-heartbeat`. The log names only the class of the exception. The application closes the handler.
- **The nodes inherit both.** The clients a cluster or a client of a sentinel opens use its logger and its handler
  unless `node { }` or `sentinelNode { }` sets others.

### Changed

- **Breaking: `kredis-shutdown` is gone.** `ShutdownPlanBuilder.redis` and `consumer` moved next to what they close: for
  a client and a consumer to `com.davils.kredis.core`, for a cluster to `com.davils.kredis.cluster`, for a client of a
  sentinel to `com.davils.kredis.sentinel` and for a Pub/Sub to `com.davils.kredis.pubsub`. `kredis-core` now brings
  `knot-shutdown`.
- **Breaking: `kredis-kheck` is gone.** `logEvents` and `EventLogs` are replaced by `logger` in the builders, with the
  same messages, levels and fields for clients and Pub/Subs, and records of clusters, sentinels and patterns as well.
  Kredis needs only the logging API `com.davils:kore-kheck`, which `kredis-core` brings, and no engine.
- **Breaking: krypt 2.0.0 offers only hybrid post-quantum groups for TLS.** A server that knows neither
  `X25519MLKEM768` nor `SecP256r1MLKEM768` nor `SecP384r1MLKEM1024` refuses the handshake. Kredis weakens nothing on
  its own; see the migration.
- **Kredis builds on Kore 3.4.1, konfetti 2.1.1, kollect 3.0.0, kontinuity 3.0.0, Konnect 2.1.0, Knot 4.0.0 and krypt
  2.0.0**, the newest releases.
- **Built with Kotlin 2.5.0, Kreate 5.12.0 and Gradle 9.9.4**, with language version 2.5 and API version 2.4; the
  pipeline runs kotlin-workflow 2.2.0.
- **Kredis takes part in local development with Kreate.** A build of an upstream Davils library installed with
  `kreateLocalPublish` on the same machine replaces the release; the pipeline removes the trust rule for local
  builds before every CI build.
- **The entries of the version catalog are grouped and commented** after the layout of Kore.

### Fixed

- **A cancellation thrown by foreign code that does not suspend no longer ends the caller.** Kore 3.0.0 removed
  `contained`; codecs, decoders, the address map, the acceptance of a sentinel, the connectors of a sentinel, the
  creation of a TLS engine and the resolution of a host name now run through `isolated`, so a
  `CancellationException` they throw is a failure of that code, as every other exception is, instead of silently
  ending the calling coroutine.
- **An unexpected exception no longer ends the subscriptions of a Pub/Sub for good.** It is reported, and the
  subscriptions are opened again after a second.

### Migration

- Remove the dependencies `com.davils:kredis-shutdown` and `com.davils:kredis-kheck`; the BOM no longer lists them.
- Replace the import `com.davils.kredis.shutdown.redis` with `com.davils.kredis.core.redis`,
  `com.davils.kredis.cluster.redis`, `com.davils.kredis.sentinel.redis` or `com.davils.kredis.pubsub.redis`, depending
  on what it closes, and `com.davils.kredis.shutdown.consumer` with `com.davils.kredis.core.consumer`. The calls stay
  the same.
- Replace `logEvents(bus, logger, scope)` with `logger = …` in every builder. The event bus is needed only for listeners
  of the application.
- Replace the logging API `com.davils:kheck-api` with `com.davils:kore-kheck` and the imports `com.davils.kheck.api` →
  `com.davils.kore.kheck`.
- Check that the server offers a hybrid group before the update. Redis has no setting of its own for the groups and
  takes them from its OpenSSL, which offers `X25519MLKEM768` by default since 3.5. Otherwise update OpenSSL or extend
  `Groups` in the OpenSSL configuration of the server, which is the better way, or name classical groups in the
  `TlsContext` of the application, such as
  `namedGroups = listOf(NamedGroup.X25519MlKem768, NamedGroup.X25519, NamedGroup.Secp256r1)`, which gives up the
  protection against an attacker who records traffic today and decrypts it later.
- An application that uses Kredis moves to konfetti 2, kollect 3, kontinuity 3, Konnect 2, Knot 4 and krypt 2 as well.

## 1.0.0 - 2026-11-28

### Added

- **`kredis-core`, the client.** An own RESP2 and RESP3 codec that reads every reply within limits; a non-blocking
  transport on `AsynchronousSocketChannel` with an own `SSLEngine` channel through a krypt `TlsContext`, TLS 1.3 by
  default and the system trust refused, so nothing is read from the file system; a handshake with `HELLO`, `AUTH`,
  `CLIENT SETNAME`, `CLIENT SETINFO` and `SELECT` and a fallback to RESP2; credentials as `SecretText` through a
  provider with reauthentication of long-lived connections; multiplexed connections with orphaned replies, a pool
  with eviction and heartbeats as coroutines of the caller's scope; host resolution through a `Resolver` on the
  caller's dispatcher.
- **Commands as values.** Every command carries its decoder and its safety; `execute`, `pipeline`, `exclusive` and
  `transaction` with `WATCH` return an `Outcome` with a classified `ClientFailure`; retries, breaker, bulkhead, rate
  limiter and time limiter of kontinuity that never repeat an unsafe command that may have reached the server;
  replica reads through `ROLE`; client tracking with invalidations; events, meters, spans, health and drain.
- **Shared writes.** Concurrent calls on one connection hand their encoded commands to a short-lived writer that
  sends them in bounded batches of at most 16 KiB and 1024 frames, a pipeline or a transaction always whole, and TLS
  seals the records of one batch into one socket write; replies still match their callers in wire order.
- **Connection setup, blocking calls and failures.** Commands every new connection sends after its handshake through
  `connection { setup(...) }`, validated against what Kredis owns; `block` on a client, a cluster and a sentinel for
  blocking commands and `execute` for commands that were validated when they were built; `ClientFailure.Unavailable`
  for a missing primary or an unserved slot; `ClientEvent.ReauthenticationFailed` and its meter for refused fresh
  credentials; one `AddressMap` in `com.davils.kredis.core.endpoint` for the cluster and the sentinel.
- **`kredis-commands`.** Strings, keys, hashes with field expiry, lists with blocking pops, sets, sorted sets, streams
  with consumer groups, bitmaps and `BITFIELD`, geo, HyperLogLog, server and connection commands, `WAIT` and
  `WAITAOF`, and scans as flows.
- **`kredis-pubsub`.** Channels, patterns and shard channels as cold flows on one connection of their own over RESP3 or
  RESP2, counted topics, resubscription after a backoff, bounded buffers per subscriber, publishing and keyspace
  channels with escaped globs.
- **`kredis-scripting`.** Scripts by their digest with one fallback to their source on `NOSCRIPT`, read-only scripts,
  and functions: load, list, call, delete, dump and restore.
- **`kredis-cluster`.** Slot routing with hash tags through the topology of `CLUSTER SHARDS`, capped `MOVED` and
  `ASK` redirects only inside the topology or the address map, refreshes on an interval and after a redirect,
  pipelines split per node, transactions and exclusive scopes pinned to a slot, replica reads through `READONLY` and
  drain.
- **`kredis-sentinel`.** Discovery of the primary through the sentinels, failover through `+switch-master`, one retry
  of a write a demoted primary refused, pipelines, transactions and exclusive scopes on the primary, replica reads,
  an address map, an own client configuration for the sentinels and drain.
- **`kredis-search`, `kredis-timeseries` and `kredis-probabilistic`.** Indexes, queries with escaping of every term,
  aggregations and cursors as flows; series, samples, ranges, compaction rules and label filters that refuse
  keywords; Bloom and cuckoo filters, count-min sketches, top-k and t-digest.
- **`kredis-serialization`.** Codecs of kotlinx-serialization for JSON, CBOR and ProtoBuf with size and depth limits,
  and the JSON documents of Redis with validated paths.
- **`kredis-cache`.** A shared cache with namespaces, tenants, expiry, single-flight loading, invalidation of a
  namespace by an escaped prefix, a near cache through client tracking and a backend in memory.
- **`kredis-patterns`.** Locks with fencing tokens and a watchdog that gives a lease up before it could run out
  unconfirmed, leader election as a `StateFlow`, token bucket and sliding window rate limiters as Lua scripts and as a
  stage of kontinuity, an idempotency store with owner-checked claims and a work queue on streams with redelivery and
  dead letters.
- **`kredis-shutdown`, `kredis-kheck` and `kredis-environment`.** Clients, clusters, sentinels, Pub/Subs and consumers in the orderly shutdown of
  Knot, the events of Kredis as logs of kheck, and a client described from the `REDIS_*` variables.

### Security

- **`kredis-patterns`: the watchdog of a lock never lets two owners act at once.** It counts a lease from when the
  acquire or the last confirmed renewal was sent and gives it up at `LocksConfiguration.validity`, the lease time less
  1 % and 2 ms, cancelling `withLock` and ending a leadership even while a renewal hangs; a renewal must be shorter
  than that validity.
- **`kredis-patterns`: rate limiters with different limits no longer share a count.** The key in Redis carries the
  kind, the permits and the period of the limit, so a loose limiter on a key never refills a strict one; equal limits
  still share across processes and a hash tag in the key still picks the slot. Two idempotency stores on one prefix
  are documented as one store.
- **`kredis-patterns`: a work queue hands an entry of a batch on only while it is fresh.** An entry is offered to the
  collector only within the first half of the visibility timeout after it was read; one the collector did not take
  in time stays pending for redelivery instead of reaching a second consumer while another holds it, and is counted
  as `expired`. `QueueBuilder.timeSource` sets the clock that measures it.
- **`kredis-patterns`: names keep their keys apart and in one slot.** Lock, election and queue names with a brace are
  refused, so the keys of a lock or a queue always share their hash tag in a cluster; names, keys of rate limits and
  idempotent requests and prefixes that are not well-formed UTF-16, such as text with an unpaired surrogate, are
  refused instead of collapsing into one key.
- **`kredis-cache`: ids that are not well-formed UTF-16 are no keys.** `Namespace.keyOrNull` answers `null` and
  `Namespace.key` throws for an id with an unpaired surrogate, which would otherwise share its key in Redis with
  another id.
- **`kredis-cache`: a write is never sent twice.** The `SET ... PX` of a put is unsafe, so it is tried again only when
  it provably never reached Redis; a repeated write would extend the lifetime of an entry and could overwrite a
  newer write of another process.
- **`kredis-cache`: codecs run contained.** A codec that throws while it decodes makes `get` answer
  `CacheFailure.Corrupt`; one that throws while it encodes makes `put` answer the new `CacheFailure.Unencodable`
  before anything is sent. `getOrLoad` now returns an `Outcome` and answers these failures instead of throwing; what
  the loader throws still reaches the caller.
- **`kredis-cache`: a loaded value never replaces a newer one.** `getOrLoad` writes back only when no put or
  invalidation of the process touched the key during the load, forgets the value again when one landed while it was
  written, and writes with `SET NX` in Redis, so a value another process wrote meanwhile wins.
- **`kredis-cache`: the near cache no longer serves stale entries.** It reads every entry from the primary, whose
  connections are tracked, even when the client reads from replicas; it forgets an entry again after each of its own
  writes, so with `isNoLoop` a read that raced the write is never kept; and it listens to the invalidations from the
  moment it is built.
- **`kredis-core`: replies.** A reply carries at most one RESP3 attribute, so a run of attributes no longer overflows
  the stack of the reader; anything that escapes reading breaks the connection with `ClientFailure.Protocol`, and a
  reader that ends for any reason fails every waiting call. The reply budget counts the bytes of a line, not its
  characters, and the search for the end of a line resumes where it stopped instead of rescanning the buffer.
- **`kredis-core`: hashing.** `Key` and `Value` are `Comparable`, so maps of fields whose hashes collide decode in
  time that grows with their number.
- **`kredis-core`: pushes.** A push on a connection nobody listens to breaks it; the push buffer of a listened
  connection is also bounded by bytes through `connection { pushBufferBytes }`, and
  `DedicatedConnection.pushes` is a `Flow`.
- **`kredis-core`: TLS.** A context that does not verify the host name (`ViolationCodes.TLS_UNVERIFIED`), that offers
  TLS 1.2 (`ViolationCodes.TLS_OUTDATED`) or that names the server itself is refused, and a handshake that settles on
  another version than TLS 1.3 fails.
- **`kredis-core`: connections.** A connection whose handshake was cancelled or failed is closed, `Client.close()`
  closes lent pool connections, a connection that leaves 16 calls in a row unanswered or does not finish a write
  within the command timeout breaks, closed dedicated connections are forgotten, and the heartbeat and
  reauthentication claim an idle pool connection before they use it.
- **`kredis-core`: text of the server.** The fields of the greeting are capped at `ServerInfo.MAX_FIELD_LENGTH`, and
  `ServerInfo` and `Reply.Verbatim` escape server text in `toString`.
- **`kredis-pubsub`.** A subscription the server refuses, such as by its ACL, ends only the flows that asked for a
  refused topic with a `SubscriptionRefusedException`; the connection and the other subscriptions carry on, every
  flow is subscribed on its own after a reconnect, and the backoff starts over only after the server confirmed a
  subscription.
- **`kredis-cluster`: topologies.** A `CLUSTER SHARDS` answer that names a slot twice, in one shard or across shards,
  is refused as a whole, so overlapping ranges no longer cost minutes of work; the id of a node is escaped in its
  text.
- **`kredis-cluster`: refreshes.** Requested refreshes are at least `minRefreshInterval` apart, one second by default,
  and every refresh ends after `refreshTimeout`, ten seconds by default; it asks the first known primary, then the
  seeds, then the other nodes.
- **`kredis-cluster`: clients of nodes.** A client built after `close()` is closed at once, a node that leaves the
  topology is drained for up to five seconds before it is closed, and `drain` also waits for calls between nodes.
- **`kredis-cluster`: keyless scans.** `SCAN` without keys is refused with `UnsupportedReason.CrossSlot` instead of
  mixing the cursors of the primaries; `Cluster.eachPrimary` walks every primary with its own cursor.
- **`kredis-sentinel`: answers of sentinels.** Duplicate replicas and the primary are dropped from a replica list, the
  client of the primary is built contained, so a hostile answer fails as a value and the next sentinel is asked;
  replicas must confirm their role, sentinels are learned only from an answer whose primary was confirmed and
  forgotten when the latest one no longer names them, a reordered replica list keeps the client, and
  `acceptAddress` filters every announced address.
- **`kredis-sentinel`: lifecycle.** Clients built after `close()` are closed, the previous primary client is closed
  even when the retirement is cancelled, and a refused subscription to `+switch-master` falls back to the periodic
  lookup with `SentinelEvent.SwitchesRefused`.
- **`kredis-environment`.** A `REDIS_URL` with a raw `?`, `#`, a second `@` or brackets outside an IPv6 host is
  refused, reserved characters in the user information must be percent-encoded, and the password of a `Url` is a
  `SecretText` outside its hash code.
- **`kredis-serialization`: nesting.** CBOR is scanned for its nesting without recursion, a ProtoBuf codec refuses a
  recursive type or one nested past the limit, other binary formats are refused, and JSON skips comments in its scan
  and sets the nesting limit of kotlinx-serialization to the same depth.
- **`kredis-serialization`: paths and retries.** `JsonPath.child` and `index` build paths from input with the name
  quoted; `JSON.DEL` is retried only for paths of names and `JSON.ARRTRIM` only for ranges that trim nothing more.
- **`kredis-commands`.** `LTRIM`, `BITOP` with `NOT` or `XOR` in place and `SDIFFSTORE` into a subtracted key are
  unsafe where a repeat changes the result; a scan ends with `ClientFailure.Protocol` after `maxEmptyPages` empty
  pages in a row; stream ids from the server must be `milliseconds-sequence` and are escaped in text.
- **`kredis-search`.** `FT.AGGREGATE WITHCURSOR` is unsafe and runs on the primary; a first synonym
  `SKIPINITIALSCAN` and an index or query of `FT.SPELLCHECK` that reads as its option are refused with
  `ViolationCodes.RESERVED_WORD`; cursors end at `Limits.MAX_CURSOR_PAGES`; the name in `SearchInfo` is escaped.
- **`kredis-scripting`.** The engine in the text of a `FunctionInfo` is escaped.
