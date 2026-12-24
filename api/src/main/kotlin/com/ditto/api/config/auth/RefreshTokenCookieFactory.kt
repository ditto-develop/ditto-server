package com.ditto.api.config.auth

import com.ditto.api.config.logging.isViaCloudFront
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseCookie
import org.springframework.stereotype.Component
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

/**
 * refreshToken을 담는 HttpOnly 쿠키를 응답에 설정한다.
 * - HttpOnly: JS(XSS)의 토큰 탈취 차단
 * - Secure/SameSite/Path: [CookieProperties]로 환경별 제어 (로컬 http는 secure=false)
 * - Max-Age: refresh 토큰 만료(ms)와 동일
 * - Domain: [CookieProperties.domain]이 있을 때만. 만료(로그아웃)도 같은 Domain 으로 보내야 그 쿠키가 지워진다.
 *   이때 `api.ditto.pics` 로 바로 온 응답은 옛 호스트 전용 쿠키도 지운다([expireHostOnlyCookieOnApiHost]).
 */
@Component
class RefreshTokenCookieFactory(
    private val cookieProperties: CookieProperties,
    private val jwtProperties: JwtProperties,
) {
    fun addTo(
        response: HttpServletResponse,
        token: String,
    ) {
        response.addHeader(
            HttpHeaders.SET_COOKIE,
            createCookie(token, jwtProperties.refreshExpirationMs / 1_000, cookieProperties.domain).toString(),
        )
        expireHostOnlyCookieOnApiHost(response)
    }

    fun expireTo(response: HttpServletResponse) {
        response.addHeader(HttpHeaders.SET_COOKIE, createCookie("", 0, cookieProperties.domain).toString())
        expireHostOnlyCookieOnApiHost(response)
    }

    /**
     * Domain 을 쓰기 전에 `api.ditto.pics` 가 심은 호스트 전용 쿠키를 지운다(ADR 0067).
     *
     * 남겨 두면 `api.ditto.pics` 로 가는 요청에 옛 쿠키와 Domain 쿠키가 함께 간다. 이름과 Path 가 같으면 브라우저는
     * 먼저 만든 옛 쿠키를 앞에 두고, `@CookieValue` 는 첫 번째를 읽는다. 옛 토큰이 이미 지워졌으면 2001로 로그아웃된다.
     *
     * CloudFront(`ditto.pics`)를 거친 응답에는 보내지 않는다. 그 호스트엔 지울 호스트 전용 쿠키가 없다.
     * 요청은 지금 처리 중인 것을 쓴다. 요청 밖(테스트 등)이면 `api.ditto.pics`로 바로 온 것으로 본다.
     */
    private fun expireHostOnlyCookieOnApiHost(response: HttpServletResponse) {
        if (cookieProperties.domain.isBlank() || currentRequestIsViaCloudFront()) return
        response.addHeader(HttpHeaders.SET_COOKIE, createCookie("", 0, domain = "").toString())
    }

    private fun currentRequestIsViaCloudFront(): Boolean =
        (RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes)?.request?.isViaCloudFront() == true

    private fun createCookie(
        value: String,
        maxAgeSeconds: Long,
        domain: String,
    ): ResponseCookie =
        ResponseCookie.from(REFRESH_TOKEN_COOKIE, value)
            .httpOnly(true)
            .secure(cookieProperties.secure)
            .sameSite(cookieProperties.sameSite)
            .path(cookieProperties.path)
            .maxAge(maxAgeSeconds)
            .domain(domain.ifBlank { null })
            .build()

    companion object {
        const val REFRESH_TOKEN_COOKIE = "refreshToken"
    }
}
