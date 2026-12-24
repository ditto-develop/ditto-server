package com.ditto.api.config.auth

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "ditto.auth.cookie")
data class CookieProperties(
    val secure: Boolean = false,
    val sameSite: String = "Lax",
    val path: String = "/api/v1/users/auth",
    /**
     * 쿠키 Domain 속성. 비우면 응답한 호스트 전용 쿠키가 된다(로컬·테스트).
     *
     * 운영은 `ditto.pics`. iOS는 `api.ditto.pics`가 심은 쿠키를 7일로 줄인다(ADR 0067).
     * 이 값을 넣으면 쿠키가 `ditto.pics`와 그 하위 도메인 모두로 가서, `ditto.pics`로 받는 refresh 가 이 제한 없이 쿠키를 다시 심는다.
     */
    val domain: String = "",
)
