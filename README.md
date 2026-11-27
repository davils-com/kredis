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
have happened.

## License

Copyright 2026 Davils. Licensed under the Apache License, Version 2.0.
