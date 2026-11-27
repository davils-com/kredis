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

import java.time.Duration

plugins {
    id("kredis.base")
}

kreate {
    assurance {
        standards {
            enabled = true
            reviewEvery = Duration.ofDays(365)

            inventory {
                includes.set(setOf("*.md", "kredis-*/src/**"))
            }

            rfc(3986) {
                note = "URI: the authority of the redis and rediss URLs kredis-environment reads, with a strict " +
                    "parser that accepts no query, fragment or path beyond the database."
            }
            rfc(6066) {
                note = "TLS extensions: the server name every TLS connection of kredis sends and verifies."
            }
            rfc(8259) {
                note = "JSON: the JSON codec of kredis-serialization and the JSON documents it stores in Redis."
            }
            rfc(7386) {
                note = "JSON Merge Patch: the patches kredis-serialization sends with JSON.MERGE."
            }
            rfc(8446) {
                note = "TLS 1.3: the version every connection of kredis negotiates through krypt-tls."
            }
            rfc(8949) {
                note = "CBOR: the binary codec of kredis-serialization."
            }
            rfc(9535) {
                note = "JSONPath: the paths kredis-serialization checks before it sends them to the server."
            }
            github("redis/redis-specifications") {
                note = "RESP2 and RESP3: the wire protocol kredis-core reads and writes, within its limits."
            }
            github("redis/redis") {
                note = "The server kredis talks to: the commands, the cluster bus, Sentinel, client tracking and ACL."
            }
            github("redis/redis-doc") {
                note = "The cluster specification kredis-cluster follows: hash slots, CRC16 and MOVED and ASK redirects."
            }
            unicode {
                note = "Untrusted keys, channel names, server messages and texts are shown through SafeText of Kore."
            }
        }
    }
}
