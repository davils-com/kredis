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

package com.davils.kredis.environment

import com.davils.kredis.core.Limits
import com.davils.kredis.core.endpoint.Host

/**
 * Reading of `redis` and `rediss` URLs: `scheme://[user[:password]@]host[:port][/database]`. Nothing else is read:
 * a query, a fragment or a path beyond the database makes the URL invalid, so no option can sneak in.
 *
 * @since 1.0.0
 */
public object Urls {
    private const val PLAIN: String = "redis://"
    private const val SECURED: String = "rediss://"
    private const val AT: Char = '@'
    private const val COLON: Char = ':'
    private const val SLASH: Char = '/'
    private const val OPEN: Char = '['
    private const val CLOSE: Char = ']'
    private const val MAX_PORT: Int = 65_535

    /**
     * Reads [text] as a URL.
     *
     * @param text the URL.
     * @return the URL, or `null` if [text] is none; nothing of [text] reaches a message.
     * @since 1.0.0
     */
    public fun parseOrNull(text: String): Url? {
        val isSecured = text.startsWith(SECURED)
        if (!isSecured && !text.startsWith(PLAIN)) return null
        val schemeLength = SECURED.length.takeIf { isSecured } ?: PLAIN.length
        return remainderOf(text.substring(schemeLength), isSecured)
    }

    private fun remainderOf(rest: String, isSecured: Boolean): Url? {
        val authority = rest.substringBefore(SLASH)
        val path = rest.substring(authority.length).removePrefix(SLASH.toString())
        val database = path.takeIf(String::isNotEmpty)?.toIntOrNull()
        val isDatabaseValid = path.isEmpty() || database in 0..Limits.MAX_DATABASE
        val user = authority.substringBeforeLast(AT, "").takeIf { authority.contains(AT) }
        val address = authority.substringAfterLast(AT)
        val parts = addressOf(address)
        val rawPassword = user?.takeIf { info -> info.contains(COLON) }?.substringAfter(COLON)
        val username = user?.run { Percent.decoded(substringBefore(COLON)) }
        val password = rawPassword?.let(Percent::decoded)
        val isUserValid = (user == null || username != null) && (rawPassword == null || password != null)
        if (!isDatabaseValid || parts == null || !isUserValid) return null
        return Url(
            isSecured = isSecured,
            host = parts.first,
            port = parts.second,
            database = database,
            username = username?.takeIf(String::isNotEmpty),
            password = password,
        )
    }

    private fun addressOf(address: String): Pair<String, Int?>? {
        val isBracketed = address.startsWith(OPEN)
        val bracketed = address.substringBefore(CLOSE).removePrefix(OPEN.toString())
        val host = bracketed.takeIf { isBracketed } ?: address.substringBefore(COLON)
        val written = "$OPEN$host$CLOSE".takeIf { isBracketed } ?: host
        val afterHost = address.removePrefix(written)
        val portText = afterHost.removePrefix(COLON.toString()).takeIf { afterHost.startsWith(COLON) }
        val port = portText?.toIntOrNull()?.takeIf { value -> value in 1..MAX_PORT }
        val isPortValid = afterHost.isEmpty() || port != null
        return (host to port).takeIf { isPortValid && Host.parseOrNull(host) != null }
    }
}
