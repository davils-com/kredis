# AGENTS.md

Binding rules for every agent and every person working in this repository. Kredis is the Redis client of Davils: its
own RESP2 and RESP3 protocol over a non-blocking socket with TLS through krypt, coroutine-native commands with typed
failures, pipelines, transactions, connection pools, replicas, client-side caching, Pub/Sub, scripts and functions,
Redis Cluster and Sentinel, the JSON, search, time series and probabilistic modules of Redis 8, a shared cache and
distributed patterns such as locks, leader election, rate limiters, idempotency and work queues, in Kotlin on the
JVM. It is built on Kore, krypt, kontinuity, Konnect, kollect, konfetti and Knot and follows their rules. It reports
through events, meters, spans and health, through the logger the caller hands in and, for unexpected failures of its
background work, through the caller's failure handler. It is published under the Apache License 2.0 and is built for
critical infrastructure, with security and correctness first.

## Repository

| Module | Artifact | Purpose |
|---|---|---|
| `kredis-core` | `com.davils:kredis-core` | The client: configuration, the transport, TLS through krypt, credentials, the handshake, multiplexed connections, pools, commands, replies and codecs, pipelines, transactions, exclusive and dedicated connections, resilience, replicas, client-side caching, failures, telemetry, logs, health, drain and the shutdown of clients and consumers |
| `kredis-commands` | `com.davils:kredis-commands` | The commands of Redis as values: strings, keys, hashes, lists, sets, sorted sets, streams, bitmaps, geo, HyperLogLog, server, connections and scans as flows |
| `kredis-pubsub` | `com.davils:kredis-pubsub` | Subscriptions to channels, patterns and shard channels as flows, with resubscription after a reconnect and keyspace notifications |
| `kredis-scripting` | `com.davils:kredis-scripting` | Lua scripts through their digest and Redis functions |
| `kredis-cluster` | `com.davils:kredis-cluster` | Redis Cluster: slot routing, redirects, topology, pipelines and transactions per slot, sharded Pub/Sub, replica reads and address mapping |
| `kredis-sentinel` | `com.davils:kredis-sentinel` | Redis Sentinel: discovery of the primary, failover, replica reads and address mapping |
| `kredis-search` | `com.davils:kredis-search` | Indexes, queries, aggregations and cursors of the search of Redis |
| `kredis-timeseries` | `com.davils:kredis-timeseries` | The time series of Redis |
| `kredis-probabilistic` | `com.davils:kredis-probabilistic` | Bloom and cuckoo filters, count-min sketches, top-k and t-digest |
| `kredis-serialization` | `com.davils:kredis-serialization` | Codecs from kotlinx-serialization for JSON, CBOR and ProtoBuf, within limits, and the JSON documents of Redis through them |
| `kredis-cache` | `com.davils:kredis-cache` | The shared cache: namespaces, expiry, single-flight loading, invalidation, a near cache through client tracking and an in-memory backend |
| `kredis-patterns` | `com.davils:kredis-patterns` | Distributed locks with fencing tokens, leader election, rate limiters, an idempotency store and a work queue on streams |
| `kredis-environment` | `com.davils:kredis-environment` | Optional configuration of a client from the `REDIS_*` variables through the environment of Knot |
| `kredis-fixture` | - | The one test harness of this repository: a scripted server for the unit tests and Redis, TLS, replicas, Cluster and Sentinel through Testcontainers with certificates issued in memory for the integration tests; never published |
| `kredis-benchmark` | - | Throughput benchmarks with JMH; never published |
| `kredis-bom` | `com.davils:kredis-bom` | The bill of materials: one version for every published Kredis module |
| `build-logic` | - | One convention plugin per Kreate concern, composed by `kredis.jvm-library` for a library module, `kredis.fixture` for the harness, `kredis.benchmark` for the benchmarks, `kredis.bom` for the BOM and `kredis.root` for the root project; they hold nothing but `plugins { }` and `kreate { }` |

`kredis-core` builds on `kore-core`, `krypt-core`, `krypt-tls`, `kontinuity-retry`, `kontinuity-circuit-breaker`,
`kontinuity-bulkhead`, `kontinuity-rate-limiter`, `kontinuity-time-limiter`, `konnect-core`,
`konnect-internet-protocol`, `kollect-core`, `konfetti-core`, `kore-kheck`, `knot-failure`, `knot-shutdown`,
`kotlinx-coroutines-core` and `kotlinx-io`. Every other module builds on `kredis-core`. The environment of Knot is
reached only through the optional `kredis-environment`. Kredis has no integration with kontext. The code is ported
from the Redis client of an internal Davils project and hardened on the way.

The root package of a module is `com.davils.kredis.<module without kredis- and without hyphens>`, such as
`com.davils.kredis.core` or `com.davils.kredis.pubsub`. Its Java module, declared in `src/main/java/module-info.java`,
has the same name and exports only packages with public API, never an `internal` package.

Validation, violations, builders, outcomes and the `Davils*` annotations come from Kore (`com.davils.kore.core`),
secrets and TLS from krypt, resilience from kontinuity, addresses and ports from Konnect, meters, spans and health
from kollect and events from konfetti. Kredis never builds a second one of these.

## Targets

Every module is a plain JVM library on JDK 25, built with `kredis.jvm-library`. Code lives in `src/main/kotlin`,
tests in `src/unitTest/kotlin` and, where they need a server, in `src/integrationTest/kotlin`.

## Verify

```bash
./gradlew check
```

Nothing is done until it is green. `check` compiles with warnings as errors (Kotlin with progressive mode and extra
warnings, javac with `-Xlint:all -Werror`), runs Detekt with type resolution, the Kreate rule set and `allRules` over
the main and the test sources, both test suites, Kover verification at 97 % of lines, branches and instructions, the
API and semver check, the license header check, the changelog check, every Trivy scan, the standards audit and the
Kreate assurance gate, which blocks on every finding. The gate reads OSV.dev and deps.dev and Trivy downloads its
database, so `check` needs the network. The integration tests start Redis through Testcontainers and need a Docker
daemon; the pipeline always has one. The build runs on JDK 25; `gradle/gradle-daemon-jvm.properties` pins the daemon
to it and toolchains are never downloaded.

## Code rules

Enforced by Detekt with the Kreate rule set, the `libraries` rule set, `allRules` and warnings as errors, without a
baseline, for main and test sources alike. Build scripts and `build-logic` follow the same rules, although Detekt does
not analyse them.

- **License header first.** Every `.kt`, `.kts`, `.java`, `.properties` and YAML file starts with the Apache 2.0
  header, byte for byte as in the existing files; only the files Gradle generates in `gradle/` are exempt.
- **No comments.** No `//`, no `/* */` other than the license header. Names, types and tests carry the intent.
- **KDoc on public API only**, with `@param`, `@return`, `@throws` and `@since`, and never on internal or private
  declarations; protected members of public open or abstract classes are API and get KDoc. A new declaration gets the
  version it first ships in; existing `@since` values never change. KDoc states what a caller must know: behaviour on
  invalid input, the limits that apply, thread safety, what is retried and every security consideration.
- **No `else`.** Return early; a `when` over a sealed type or an enum is exhaustive without `else ->`. At most two
  `return` statements per function.
- **At most two chained calls.** Name intermediate results and computed conditions.
- **Named arguments** for every call with more than three arguments or with several arguments of one type.
- **One top-level type per file**, named after it; a file of functions is named after its role.
- **No package for a single file**, except the root package and `internal` packages.
- **No `!!`, no `lateinit`.** Model absence as a type or return early.
- **Explicit API.** Everything is `internal` unless a consumer needs it. API shared between the modules of Kredis
  but not meant for consumers is public and carries `@DavilsInternal`.
- **Names.** No type, file, function or property carries the name of the library or of Redis as a prefix: `Client`,
  `Command` and `Reply`, never `KredisClient` or `RedisCommand`. The package says where a declaration comes from.
  Where a name meets a foreign type of the same name, the foreign type is imported with an alias. The ids of the
  Gradle plugins in `build-logic` keep their `kredis.` prefix.
- **Immutable values.** Public types are immutable; public collections are built with `immutableList()` and the like.
- **No public `data class`.** Write a regular class with `equals`, `hashCode` and `toString`; `value class` stays
  allowed.
- **Explicit return types** on public functions with an expression body or a result; a block body that returns
  nothing omits `: Unit`.
- **Kotlin first**, Java only where Kotlin offers no equivalent. Atomics come from `kotlin.concurrent.atomics`,
  through a local `@OptIn(ExperimentalAtomicApi::class)`. Experimental Kotlin API never appears in a public signature.
- **Configuration is a DSL** on `ValidatingBuilder` of Kore with `@DavilsDsl`; every setter calls `checkOpen()`,
  every rule reports under the path of its property with a stable `ViolationCode` of `ViolationCodes`, and every
  problem of a configuration is reported at once.
- **Expected failures are values.** Every call that reaches the server returns an `Outcome` of Kore with a
  `ClientFailure`; exceptions are left to programming errors and to failures of the code a caller hands in. `require`,
  `check` and `error` never guard input a caller cannot validate beforehand.
- **Foreign code is contained.** Every call into code a caller hands in, such as a codec, a decoder, a credentials
  provider or a loader, runs inside `isolated` (when it does not suspend) or `attempted` (when it suspends) of Kore
  or calls `rethrowIfFatal()` first in its `catch`.
- **Nothing blocks.** Every operation that waits is a suspend function or a `Flow`. No `runBlocking`, no
  `Thread.sleep`, no blocking socket. The one blocking call of the JDK that remains, the resolution of a host name,
  runs only through the `Resolver` on the dispatcher the caller hands in.
- **Nothing global.** No mutable singletons, no static configuration, no threads or timers of the library's own:
  every coroutine runs in the scope and on the dispatcher the caller hands in. Recurring work, such as heartbeats,
  eviction and topology refreshes, is a coroutine of that scope.
- **Logs go to the logger of the caller.** Kredis writes only to the `Logger` of `kore-kheck` a builder takes,
  `Logger.None` by default, through a `Reporter` and the log of its module, such as `ClientLog`. A record has a
  constant message and named fields. It carries no secret, key, value, payload, channel name or text of the server,
  and of an unexpected failure only the name of its class. A logger that throws never breaks Kredis.
- **No background failure is lost.** A coroutine nobody waits for reports an unexpected failure through its
  `Reporter`: to the log and to the `FailureHandler` of `knot-failure` a builder takes, from the origin
  `redis-<component>-<loop>`. An expected failure stays a return value and never goes there. Kredis never closes the
  handler of the caller.

## Security rules

Everything a caller hands in and everything the server or the network answers may come from an attacker: host names,
keys, values, channel names, patterns, scripts, queries, server messages, push messages, topology answers and
redirects. Kredis is built so that a mistake of a caller fails closed.

- **Nothing is read from the file system and nothing is written to it.** No file, no trust store or key store of the
  JDK, no system property and no environment variable outside `kredis-environment`. A TLS configuration that includes
  the system trust is refused, because it would read the `cacerts` of the JDK. Material comes from memory or through
  an interface the application implements, such as krypt's material sources or the credentials provider.
- **TLS is on and verified.** Every connection speaks TLS 1.3 through a krypt `TlsContext` and checks the name of the
  server. Turning TLS off needs an explicit opt-in, and sending a password over a connection without TLS is refused
  by the validation of the configuration.
- **Commands are never put together from text.** A command is an array of bulk strings; a key, a value, a channel or
  a pattern is an argument and never split or joined. A glob pattern built from input escapes every special character.
  Every place that builds a pattern, a query of the search or a path of a JSON document has an injection test.
- **Answers are parsed within limits.** Every reply is read against the `Limits` of `kredis-core`: the length of a
  line, of a bulk string and of an aggregate and the depth of nesting. A redirect goes only to a node of the known
  topology or of the address map, and the number of redirects is capped.
- **Secrets stay secret.** A password is a `SecretText` of krypt, revealed for the shortest time the handshake needs
  and never kept as a `String`. No event, span, meter, message or `toString` carries a secret, a key, a value, a
  payload or the text of a server message unless the application switched the diagnostics on, and then only through
  `SafeText`.
- **Limits before work.** Every input is checked against the `Limits` of its module before work that grows with it;
  nothing is truncated silently, and every limit is tested at the limit and one past it.
- **A retry never repeats what left the process.** Every command declares its safety: read-only, idempotent or
  unsafe. An unsafe command is retried only when it provably never reached the server; a failure whose result is
  unknown is never retried for it.
- **Secure randomness only.** No `java.util.Random`, `kotlin.random.Random` or `ThreadLocalRandom`.

## Tests

- Kotest `FunSpec` only, Kotest assertions only, no mocking library; fakes come from `kredis-fixture`.
- One `context` per behaviour or function; test names read as sentences.
- `src/unitTest/kotlin` is fast and isolated: no I/O, no network, no server. The client is built on its internal
  transport seam with the scripted server of `kredis-fixture`.
- `src/integrationTest/kotlin` runs against real Redis through `kredis-fixture`, pinned by digest. A spec that needs
  Docker is guarded by it; the pipeline always provides it.
- A test lives in the package of the code it tests. A fixture lives in the `fixture` folder of the only subpackage
  that uses it, or in the shared `fixture` folder of the area; a `fixture` folder holds at least two files.
  `src/test` is rejected by the build.
- Property tests with adversarial generators for every parser and every security invariant.
- Every change ships with its tests; a fixed weakness ships with a test that would have caught it.

## Build

- Every module applies exactly one plugin, `id("kredis.jvm-library")`, `id("kredis.fixture")`,
  `id("kredis.benchmark")` or `id("kredis.bom")`, and declares nothing but its description and its dependencies; a
  library whose code is serialized through generated serializers also applies `id("kredis.serialization")`. Detekt,
  Kover, Kotest, Trivy, the compiler and publishing are configured only in `build-logic`, through Kreate.
- `build-logic` holds no Kotlin classes, no tasks of its own and no Gradle API calls beyond reading the version
  catalog. Every plugin in it configures one Kreate concern and applies `kredis.base`:

  | Plugin | Configures |
  |---|---|
  | `kredis.base` | The Kreate plugin, the group and the version |
  | `kredis.dependency-locking` | Strict locking of every configuration |
  | `kredis.git-hooks` | The Git hooks |
  | `kredis.trivy` | Every Trivy scan |
  | `kredis.assurance` | The assurance gate and its `ignore` rules |
  | `kredis.standards` | The standards Kredis follows, reviewed into `standards.lock` |
  | `kredis.platform` | The JDK, the Kotlin compiler and the Java module name |
  | `kredis.serialization` | The compiler plugin of kotlinx-serialization |
  | `kredis.testing` | Kotest and the test suites |
  | `kredis.integration-testing` | The integration test suite |
  | `kredis.detekt` | Detekt and its reports |
  | `kredis.coverage` | Kover and its verification |
  | `kredis.api-validation` | The API dump and the semver check |
  | `kredis.docs` | Dokka |
  | `kredis.publish` | The POM, the release guard and the Davils repository |
  | `kredis.archives` | The legal files and the manifest of every archive |
  | `kredis.tool-classpaths` | The version floors on the class paths of the build tools |
  | `kredis.benchmark` | JMH through kotlinx-benchmark and the regression check |
  | `kredis.changelog` | The changelog check |
  | `kredis.license-header` | The license header check |

- Dependencies are declared in `gradle/libs.versions.toml`. Libraries of JetBrains and of Davils may be added when
  they are needed; every other dependency needs the approval of a maintainer. kontinuity and Konnect are direct
  dependencies of the core, never optional modules; so are `kore-kheck`, `knot-failure` and `knot-shutdown`. The engine
  of kheck is no dependency, not even in a test. An integration with another Davils library that a consumer may not
  want, such as the environment of Knot, is an optional module of its own.
- Only `repo.davils.com` serves `com.davils` and its subgroups, through `exclusiveContent`. Everything else comes from
  Maven Central, except the Gradle plugins only the Gradle Plugin Portal has. Nothing is ever resolved from
  `mavenLocal()`; a local build installed by `kreateLocalPublish` comes only through the repository the Kreate
  settings plugin declares, and only while local mode is on, never in CI.
- After a dependency changes, refresh the locks and the verification metadata and review what changed:

  ```bash
  ./gradlew kreateResolveAndLockAll :build-logic:dependencies --write-locks --no-configuration-cache
  ```

  ```bash
  ./gradlew --write-verification-metadata pgp,sha256 --export-keys --no-configuration-cache check
  ```

- Kredis builds only with released versions of Kreate and the Davils libraries. `gradle/verification-metadata.xml`
  trusts `com.davils` artifacts only by the signature of the Davils release key
  `36F578E8AD2D4391E0FA6C18154C625FAD370063`. The one exception for unsigned builds is the exact trust rule of Kreate
  for `-local-SNAPSHOT` builds, which the pipeline removes before every CI build; no other trust rule for unsigned or
  snapshot artifacts is ever added.
- A finding of the assurance gate that is a known, harmless property of a dependency gets an `ignore` rule in
  `build-logic/src/main/kotlin/kredis.assurance.gradle.kts`, with a reason, the exact module and an expiry date no
  more than six months ahead. CRITICAL and HIGH findings can never be ignored.

## Public API

The `api/*.api` dumps are the contract. `kreateApiCheck` fails on every unrecorded change and `kreateApiSemverCheck`
on a version that does not match it. A deliberate change is recorded with `./gradlew kreateApiDump` and gets a
`CHANGELOG.md` entry. A breaking change needs a major version and a commit marked as breaking. Deprecate before
removing: `@Deprecated` with a `ReplaceWith`, for at least one minor release.

## Releases

The version lives in `gradle.properties` and nowhere else. Every build without a release tag is a `-SNAPSHOT`. A
release is a tag without a `v`, such as `1.0.0`, that equals that version and sits on a commit of `main`. Snapshots go
to `https://repo.davils.com/snapshots`, releases to `https://repo.davils.com/releases`, and never to Maven Central.

## Git

Conventional Commits in English with the module as scope, such as `feat(core): ...`, `fix(cluster): ...` or
`test(fixture): ...`. Small commits, one concern each. Commit only when asked. Commits are signed. No
`Co-Authored-By` trailer and no other attribution to tools or AI assistants.
