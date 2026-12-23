# Security Policy

## Supported Versions

Security fixes are released for the latest minor version of the current major release.

| Version | Supported |
|---------|-----------|
| 2.0.x   | Yes       |
| < 2.0   | No        |

## Reporting a Vulnerability

**Do not open a public issue for a security problem.**

Report it privately through GitHub's
[private vulnerability reporting](https://github.com/davils-com/kredis/security/advisories/new),
or by email to development@davils.com.

Please include:

- the affected Kredis version, module, Redis version and JDK,
- a description of the impact — what an attacker gains,
- the steps to reproduce it, ideally as a minimal Kotlin snippet or test,
- any mitigation you are already aware of.

We acknowledge a report within three working days and agree on a disclosure date with you.

## Threat Model

Kredis is a library: it runs with the privileges of the application that uses it and talks to Redis servers the
application names. It treats as untrusted everything that does not come from the code of the application: the
network between the application and the server, every reply and push message of the server, the text of server
errors, the topology a cluster or a sentinel reports, redirects, keys, values, channel names, patterns and queries.

Kredis guarantees:

- **No connection without TLS 1.3**, unless the application switches TLS off explicitly, and no password over a
  connection without TLS. Trust comes from the krypt `TlsContext` the application hands in; a context that includes
  the trust store of the JDK, offers TLS 1.2, does not verify the name of the server or names the server itself is
  refused, and a handshake that settles on anything but TLS 1.3 fails. The key exchange uses the groups of that
  context, by default only hybrid ones with ML-KEM; Kredis never adds a classical group when a server refuses them.
- **Nothing is read from the file system and nothing is written to it.** Kredis reads no file, no key store, no
  system property and no environment variable; only the optional `kredis-environment` reads the `REDIS_*` variables,
  and it never reads a file a variable names.
- **Nothing blocks a thread.** Every operation suspends; the resolution of a host name runs through the `Resolver`
  on the dispatcher the application hands in.
- **No command from text.** Every command is an array of bulk strings, so a key or a value can never become a second
  command. Glob patterns and search queries built from input are escaped, JSON paths built through
  `JsonPath.child` and `JsonPath.index` quote every name, and the words a command of Redis reads as options are
  refused where input could stand in their place.
- **Bounded parsing.** Every reply is read against limits for lines, bulk strings, aggregates and nesting; a reply
  past a limit closes the connection with a typed failure instead of growing without bound. A reply carries at most
  one attribute, pushes are refused on connections nobody listens to and bounded in bytes where someone does, maps of
  keys and values stay fast when their hashes collide, and a topology that claims a slot twice is refused.
- **No secret in telemetry.** Passwords are `SecretText`s of krypt; events, spans, meters, log records and failures
  carry neither keys nor values nor payloads nor the text of server errors, unless the application switches the
  diagnostics on, and then only escaped through `SafeText`. An unexpected failure is logged only with its class.
- **No repetition of work that left the process.** An unsafe command whose result is unknown is never retried.
- **Redirects stay inside the topology.** A cluster redirect leads only to an address of the known topology or of
  the address map of the application, and redirects are capped. A sentinel names the primary and its replicas: Kredis
  follows a primary only after it confirms its role, learns other sentinels only from a confirmed answer, refuses
  replicas that do not answer as replicas and asks the `acceptAddress` filter of the application about every
  address it is told; every connection it opens there is held to the same TLS and the same name check.

## Scope

The following are **in scope**:

- a way to make Kredis connect without TLS, send a password without TLS or trust a server it should not trust,
- a way to make Kredis read or write a file, a system property or an environment variable,
- command injection through any API of Kredis,
- a secret, a key, a value, a payload or an unescaped server message in an event, span, meter, log record, failure or
  `toString`,
- a retry that repeats an unsafe command whose result is unknown,
- replies, push messages or topologies that make Kredis use unbounded memory or CPU, follow a redirect outside the
  topology or crash with an unexpected exception.

The following are **not** vulnerabilities in Kredis:

- a vulnerability in the JDK, Redis or a Davils library — report those to the respective project,
- scripts, functions and queries an application writes itself, and the ACL rules of its server,
- `kredis-fixture` and `kredis-benchmark`, which are never published.

## Known Limitations

- **The JDK runs the completion handlers of the socket.** Kredis reads and writes through
  `AsynchronousSocketChannel`. Without a channel group of the application, the JDK completes these operations on the
  threads of its default group; Kredis resumes every coroutine on the dispatcher of the application right away and
  starts no thread of its own. An application that wants the threads under its control hands in its own group.
- **Host names are resolved by the resolver of the platform.** The default `Resolver` asks `InetAddress` on the
  dispatcher of the application, which consults the resolver configuration of the operating system. An application
  that must not depend on it hands in its own `Resolver` or uses IP addresses.
- **The password leaves the process as bytes of the handshake.** Kredis reveals the `SecretText` only while it writes
  the `HELLO` or `AUTH` command and keeps no copy, but the buffers of the socket hold it until they are reused.

- **Raw expressions of the search are trusted text.** `Query.Raw`, the `APPLY` and `FILTER` expressions of an
  aggregation and the `FILTER` of an index travel as one argument each, so they cannot change the structure of the
  command, but their meaning is the application's. Input belongs into `PARAMS`, never into such an expression.
- **`JsonPath.parse` reads trusted text.** A path parsed from input can select more than the application meant;
  input belongs into `JsonPath.child` and `JsonPath.index`.
- **A ProtoBuf type is judged by its descriptor.** Recursive types are refused through their descriptor, so a
  hand-written serializer that recurses while it declares a flat descriptor is not caught.
- **The time series of Redis scan their arguments for keywords.** Kredis refuses labels that read as a keyword, but a
  key is opaque bytes: a key named like an option, such as `RETENTION`, can be misread by the server in `TS.CREATE`.

- **The failure handler gets exceptions as they were thrown.** The message of an exception from a codec, an address map
  or other code of the application may hold a part of a value. Kredis keeps it out of the log but hands the exception
  to the `FailureHandler` of the application, whose sinks decide where it goes.

## Verifying a Release

Releases are published to `https://repo.davils.com/releases` and signed with the release key of Davils, fingerprint
`36F578E8AD2D4391E0FA6C18154C625FAD370063`, so a consumer can pin it as a `trusted-key` in its own
`gradle/verification-metadata.xml`. A release also carries a signed build provenance attestation made by the GitHub
Actions run that built it:

```bash
gh attestation verify kredis-core-2.0.0.jar --repo davils-com/kredis --signer-repo davils-com/kotlin-workflow
```

Snapshots in `https://repo.davils.com/snapshots` are neither signed nor attested and are not meant for production.
