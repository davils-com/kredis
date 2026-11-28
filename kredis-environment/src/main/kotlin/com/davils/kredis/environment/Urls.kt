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
import com.davils.krypt.core.SecretText

/**
 * Reading of `redis` and `rediss` URLs: `scheme://[user[:password]@]host[:port][/database]`. Nothing else is read:
 * a query, a fragment or a path beyond the database makes the URL invalid, so no option can sneak in.
 *
 * The reading is strict, so that every other reader of the same text, such as `java.net.URI` or a WHATWG parser,
 * agrees on the host the credentials go to. A raw `?` or `#` anywhere, more than one raw `@`, and a `[` or `]`
 * anywhere but around an IPv6 host make the URL invalid. The user information allows only the unreserved and
 * sub-delimiter characters of RFC 3986, `:` and percent escapes; every other character, such as `@`, `/`, `?`, `#`,
 * `[`, `]`, a space or a character outside ASCII, must be percent-encoded. Its first `:` separates the user from
 * the password. The password is decoded straight into a krypt `SecretText` and never kept as a `String`.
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
    private const val FORBIDDEN: String = "?#"
    private const val USER_SYMBOLS: String = "-._~!$&'()*+,;=:%"
    private const val BRACKETS: Int = 2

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
        val isShapeValid = rest.none { character -> character in FORBIDDEN } && rest.count { it == AT } <= 1
        val authority = rest.substringBefore(SLASH)
        val path = rest.substring(authority.length).removePrefix(SLASH.toString())
        val database = path.takeIf(String::isNotEmpty)?.toIntOrNull()
        val isDatabaseValid = path.isEmpty() || database in 0..Limits.MAX_DATABASE
        val user = authority.substringBefore(AT).takeIf { authority.contains(AT) }
        val parts = addressOf(authority.substringAfter(AT))
        if (!isShapeValid || !isDatabaseValid || parts == null) return null
        return credentialsOf(user)?.let { credentials ->
            Url(
                isSecured = isSecured,
                host = parts.first,
                port = parts.second,
                database = database,
                username = credentials.first,
                password = credentials.second,
            )
        }
    }

    private fun credentialsOf(user: String?): Pair<String?, SecretText?>? {
        if (user == null) return null to null
        val rawPassword = user.takeIf { info -> info.contains(COLON) }?.substringAfter(COLON)
        val username = Percent.decoded(user.substringBefore(COLON))?.takeIf { user.all(::isUserCharacter) }
        val password = rawPassword?.takeIf { username != null }?.let(Percent::secret)
        val isValid = username != null && (rawPassword == null || password != null)
        return (username?.takeIf(String::isNotEmpty) to password).takeIf { isValid }
    }

    private fun isUserCharacter(character: Char): Boolean =
        character in 'a'..'z' || character in 'A'..'Z' || character in '0'..'9' || character in USER_SYMBOLS

    private fun addressOf(address: String): Pair<String, Int?>? {
        val isBracketed = address.startsWith(OPEN)
        val bracketed = address.substringBefore(CLOSE).removePrefix(OPEN.toString())
        val host = bracketed.takeIf { isBracketed } ?: address.substringBefore(COLON)
        val written = "$OPEN$host$CLOSE".takeIf { isBracketed } ?: host
        val afterHost = address.removePrefix(written)
        val portText = afterHost.removePrefix(COLON.toString()).takeIf { afterHost.startsWith(COLON) }
        val port = portText?.toIntOrNull()?.takeIf { value -> value in 1..MAX_PORT }
        val isPortValid = afterHost.isEmpty() || port != null
        val brackets = address.count { character -> character == OPEN || character == CLOSE }
        val isIpv6 = isBracketed && brackets == BRACKETS && host.contains(COLON)
        val areBracketsValid = brackets == 0 || isIpv6
        return (host to port).takeIf { isPortValid && areBracketsValid && Host.parseOrNull(host) != null }
    }
}
