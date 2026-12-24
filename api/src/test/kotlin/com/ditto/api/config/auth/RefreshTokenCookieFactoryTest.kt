package com.ditto.api.config.auth

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

class RefreshTokenCookieFactoryTest : FreeSpec(
    {
        val jwtProperties = JwtProperties(
            secret = "test-jwt-secret-key-must-be-at-least-256-bits-long-for-hmac-sha-testing",
            expirationMs = 3_600_000L,
            refreshExpirationMs = 1_209_600_000L,
        )

        fun request(viaCloudFront: Boolean) = MockHttpServletRequest().apply {
            if (viaCloudFront) addHeader("X-Amz-Cf-Id", "edge-request-id")
        }

        fun setCookies(
            domain: String,
            viaCloudFront: Boolean = false,
            block: RefreshTokenCookieFactory.(MockHttpServletResponse) -> Unit,
        ): List<String> {
            val factory = RefreshTokenCookieFactory(CookieProperties(secure = true, domain = domain), jwtProperties)
            val response = MockHttpServletResponse()
            RequestContextHolder.setRequestAttributes(ServletRequestAttributes(request(viaCloudFront)))
            try {
                factory.block(response)
            } finally {
                RequestContextHolder.resetRequestAttributes()
            }
            return response.getHeaders(HttpHeaders.SET_COOKIE)
        }

        "Domain 을 설정하면" - {
            "CloudFront(ditto.pics)를 거친 발급은 Domain 쿠키 하나만 심고 만료는 refresh 토큰과 같은 14일이다" {
                val cookies = setCookies("ditto.pics", viaCloudFront = true) { addTo(it, "token") }

                cookies shouldHaveSize 1
                val cookie = cookies.single()
                cookie shouldContain "refreshToken=token"
                cookie shouldContain "Domain=ditto.pics"
                cookie shouldContain "Max-Age=1209600"
                cookie shouldContain "Path=/api/v1/users/auth"
                cookie shouldContain "HttpOnly"
                cookie shouldContain "Secure"
            }

            "api.ditto.pics 로 바로 온 발급은 Domain 쿠키를 심고 옛 호스트 전용 쿠키를 지운다" {
                val cookies = setCookies("ditto.pics") { addTo(it, "token") }

                cookies shouldHaveSize 2
                cookies[0] shouldContain "Domain=ditto.pics"
                cookies[0] shouldContain "refreshToken=token"
                cookies[1] shouldStartWith "refreshToken=;"
                cookies[1] shouldContain "Max-Age=0"
                cookies[1] shouldNotContain "Domain="
            }

            "로그아웃 만료 쿠키에도 같은 Domain 을 붙인다 — 다르면 브라우저가 그 쿠키를 지우지 않는다" {
                val cookies = setCookies("ditto.pics", viaCloudFront = true) { expireTo(it) }

                cookies shouldHaveSize 1
                cookies.single() shouldContain "Domain=ditto.pics"
                cookies.single() shouldContain "Max-Age=0"
            }

            "api.ditto.pics 로 바로 온 로그아웃은 옛 호스트 전용 쿠키도 지운다" {
                val cookies = setCookies("ditto.pics") { expireTo(it) }

                cookies.map { it.contains("Domain=ditto.pics") } shouldContainExactly listOf(true, false)
            }
        }

        "Domain 이 빈 문자열(COOKIE_DOMAIN 미설정)이면 Domain 을 붙이지 않아 응답한 호스트 전용 쿠키 하나만 심는다" {
            val cookies = setCookies("") { addTo(it, "token") }

            cookies shouldHaveSize 1
            cookies.single() shouldNotContain "Domain="
        }

        "만료 쿠키는 값을 비운다" {
            setCookies("") { expireTo(it) }.single() shouldStartWith "refreshToken=;"
        }
    },
)
