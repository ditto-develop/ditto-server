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
     * 운영은 `ditto.pics`. iOS WebKit 이 앱 화면(`ditto.pics`)과 IP 대역이 다른 `api.ditto.pics` 응답의 쿠키를
     * 7일로 잘라, 앱을 7일 안 쓰면 로그인이 풀렸다(ADR 0067). 그래서 refresh·로그인을 `ditto.pics` 경로로 받고,
     * `api.ditto.pics` 에 쿠키를 가진 기기도 다음 refresh 한 번으로 `ditto.pics` 에서 쓸 쿠키를 받게 이 값을 쓴다.
     */
    val domain: String? = null,
)
