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

import com.davils.kredis.core.failure.ClientFailure

/**
 * Ends the flow of a subscription the server refused, such as a channel the ACL of the user denies with `NOPERM`,
 * or shard channels of different slots or of another node of a cluster with `CROSSSLOT` or `MOVED`. Only the flows
 * that asked for a refused topic end with it; the other subscriptions of the [PubSub] and its connection carry on.
 * Neither its message nor its `toString` shows the text of the server.
 *
 * @property failure why the server refused the subscription.
 * @since 1.0.0
 */
public class SubscriptionRefusedException(public val failure: ClientFailure) :
    RuntimeException("the server refused the subscription: $failure")
