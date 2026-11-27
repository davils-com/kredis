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

package com.davils.kredis.pubsub

/**
 * What happens to a message when the buffer of a subscriber that falls behind is full. Either way the message is
 * counted as dropped and the subscriber connection keeps reading, so one slow subscriber never stalls the others.
 *
 * @since 1.0.0
 */
public enum class Overflow {
    /**
     * The oldest buffered message makes room for the new one.
     *
     * @since 1.0.0
     */
    DropOldest,

    /**
     * The new message is dropped and the buffered ones are kept.
     *
     * @since 1.0.0
     */
    DropLatest,
}
