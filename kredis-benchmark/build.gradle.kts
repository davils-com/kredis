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

plugins {
    id("kredis.benchmark")
    id("kredis.serialization")
}

kreate {
    project {
        description = "Throughput benchmarks of Kredis, the Redis client of Davils, measured with JMH on the JVM: " +
            "round trips, pipelines and multiplexed calls of the client over loopback TCP against a responder in " +
            "the process, and the codecs of kotlinx-serialization. Never published."
    }
}

val benchmarkDependencies: List<String> = listOf(":kredis-core", ":kredis-commands", ":kredis-serialization")

configurations.matching { configuration -> configuration.name == "benchmarksImplementation" }.configureEach {
    benchmarkDependencies.forEach { path -> dependencies.add(project.dependencies.project(mapOf("path" to path))) }
}
