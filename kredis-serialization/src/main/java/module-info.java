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

/**
 * Codecs of Kredis from kotlinx-serialization for JSON, CBOR and ProtoBuf, within limits of size and nesting, and the
 * JSON documents of Redis written and read through them.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kredis.serialization {
    requires transitive com.davils.kredis.core;
    requires transitive kotlinx.serialization.core;
    requires transitive kotlinx.serialization.json;
    requires transitive kotlinx.serialization.cbor;
    requires transitive kotlinx.serialization.protobuf;

    exports com.davils.kredis.serialization;
    exports com.davils.kredis.serialization.json;
}
