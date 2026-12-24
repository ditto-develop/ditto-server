package com.ditto.api.config.auth

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletResponse

class RefreshTokenCookieFactoryTest : FreeSpec(
    {
        val jwtProperties = JwtProperties(
            secret = "test-jwt-secret-key-must-be-at-least-256-bits-long-for-hmac-sha-testing",
            expirationMs = 3_600_000L,
            refreshExpirationMs = 1_209_600_000L,
        )

        fun setCookie(domain: String?, block: RefreshTokenCookieFactory.(MockHttpServletResponse) -> Unit): String {
            val factory = RefreshTokenCookieFactory(
                CookieProperties(secure = true, domain = domain),
                jwtProperties,
            )
            val response = MockHttpServletResponse()
            factory.block(response)
            return response.getHeaders(HttpHeaders.SET_COOKIE).single()
        }

        "Domain 을 설정하면" - {
            "발급 쿠키에 Domain 을 붙이고 만료는 refresh 토큰과 같은 14일이다" {
                val cookie = setCookie("ditto.pics") { addTo(it, "token") }

                cookie shouldContain "refreshToken=token"
                cookie shouldContain "Domain=ditto.pics"
                cookie shouldContain "Max-Age=1209600"
                cookie shouldContain "Path=/api/v1/users/auth"
                cookie shouldContain "HttpOnly"
                cookie shouldContain "Secure"
            }

            "로그아웃 만료 쿠키에도 같은 Domain 을 붙인다 — 다르면 브라우저가 그 쿠키를 지우지 않는다" {
                val cookie = setCookie("ditto.pics") { expireTo(it) }

                cookie shouldContain "Domain=ditto.pics"
                cookie shouldContain "Max-Age=0"
            }
        }

        "Domain 이 비어 있으면 응답한 호스트 전용 쿠키다" - {
            "null" {
                setCookie(null) { addTo(it, "token") } shouldNotContain "Domain="
            }

            "빈 문자열(COOKIE_DOMAIN 미설정)" {
                setCookie("") { addTo(it, "token") } shouldNotContain "Domain="
            }
        }

        "만료 쿠키는 값을 비운다" {
            setCookie(null) { expireTo(it) }.startsWith("refreshToken=;") shouldBe true
        }
    },
)
