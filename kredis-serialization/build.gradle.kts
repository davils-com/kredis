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
    id("kredis.jvm-library")
    id("kredis.serialization")
}

kreate {
    project {
        description = "Codecs of Kredis from kotlinx-serialization for JSON, CBOR and ProtoBuf, within limits of size " +
            "and nesting, and the JSON documents of Redis written and read through them."
    }
}

dependencies {
    api(project(":kredis-core"))
    api(libs.kotlinx.serialization.core)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.serialization.cbor)
    api(libs.kotlinx.serialization.protobuf)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kredis-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
}
