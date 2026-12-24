package com.ditto.api.auth.controller

import com.ditto.api.auth.dto.AppleNativeLoginRequest
import com.ditto.api.auth.dto.NativeSocialLoginRequest
import com.ditto.api.auth.dto.NativeSocialLoginResponse
import com.ditto.api.auth.dto.ReviewLoginRequest
import com.ditto.api.auth.facade.OAuthFacade
import com.ditto.api.auth.service.AppleUserFieldReader
import com.ditto.api.config.auth.RefreshTokenCookieFactory
import com.ditto.common.logging.Loggable
import com.ditto.common.response.ApiResponse
import com.ditto.domain.socialaccount.entity.SocialProvider
import com.ditto.infrastructure.oauth.NativeSocialCredential
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

@RestController
class OAuthController(
    private val oAuthFacade: OAuthFacade,
    private val refreshTokenCookieFactory: RefreshTokenCookieFactory,
    private val appleUserFieldReader: AppleUserFieldReader,
) {

    @GetMapping("/api/v1/users/social-login/{provider}")
    fun login(
        @PathVariable provider: SocialProvider,
    ): ResponseEntity<Unit> {
        val authorizationUrl = oAuthFacade.getAuthorizationUrl(provider)
        return ResponseEntity.status(HttpStatus.FOUND)
            .location(URI.create(authorizationUrl))
            .build()
    }

    @GetMapping("/api/v1/users/social-login/{provider}/callback")
    fun callback(
        @PathVariable provider: SocialProvider,
        @RequestParam code: String,
        httpRequest: HttpServletRequest,
        response: HttpServletResponse,
    ): ResponseEntity<Unit> {
        val oauthLoginResult = oAuthFacade.login(provider, code)
        oauthLoginResult.refreshToken?.let { refreshTokenCookieFactory.addTo(httpRequest, response, it) }

        return ResponseEntity.status(HttpStatus.FOUND)
            .location(URI.create(oauthLoginResult.redirectUrl))
            .build()
    }

    /**
     * 애플 웹 로그인 콜백. 애플은 `scope`(name·email)를 요청하면 **`response_mode=form_post`** 로만 답하므로
     * 카카오와 달리 **POST** 로 들어온다. 폼에는 `code`·`id_token`·`state`·`user` 가 실린다.
     *
     * 인증은 함께 온 `id_token` 검증으로 끝난다. 인가 코드는 탈퇴 때 폐기할 애플 refresh token 을 받는 데만 쓴다.
     *
     * 응답은 카카오 콜백과 같은 계약이다: FE 콜백 URL 로 302 + refreshToken 은 HttpOnly 쿠키.
     */
    @Loggable
    @PostMapping(
        "/api/v1/users/social-login/APPLE/callback",
        consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE],
    )
    fun appleCallback(
        @RequestParam("id_token") idToken: String,
        @RequestParam(required = false) code: String?,
        @RequestParam(required = false) user: String?,
        httpRequest: HttpServletRequest,
        response: HttpServletResponse,
    ): ResponseEntity<Unit> {
        val loginResult = oAuthFacade.loginWithIdToken(
            provider = SocialProvider.APPLE,
            credential = NativeSocialCredential(
                token = idToken,
                // 이름은 ID 토큰이 아니라 user 폼 필드에 최초 1회만 실려 온다.
                name = appleUserFieldReader.readName(user),
                authorizationCode = code,
            ),
        )
        loginResult.refreshToken?.let { refreshTokenCookieFactory.addTo(httpRequest, response, it) }

        return ResponseEntity.status(HttpStatus.FOUND)
            .location(URI.create(loginResult.redirectUrl))
            .build()
    }

    /**
     * 네이티브 카카오 SDK가 받아온 액세스 토큰을 우리 토큰으로 교환한다(앱 전용).
     * 웹은 위 리다이렉트 경로를 그대로 쓴다 — 이 엔드포인트는 대체가 아니라 추가다.
     *
     * 제공자별 네이티브 SDK 계약이 달라 경로에 provider를 고정한다.
     * 다른 제공자가 생기면 `{provider}`로 묶지 말고 그 제공자의 경로를 따로 연다.
     */
    @Loggable
    @PostMapping("/api/v1/users/social-login/kakao/native")
    fun loginWithNativeToken(
        @Valid @RequestBody request: NativeSocialLoginRequest,
        httpRequest: HttpServletRequest,
        response: HttpServletResponse,
    ): ApiResponse<NativeSocialLoginResponse> {
        val result = oAuthFacade.loginWithNativeToken(
            provider = SocialProvider.KAKAO,
            credential = NativeSocialCredential(token = request.accessToken),
        )
        result.refreshToken?.let { refreshTokenCookieFactory.addTo(httpRequest, response, it) }

        return ApiResponse.ok(result.response)
    }

    /**
     * 애플 네이티브 SDK가 받아온 ID 토큰을 우리 토큰으로 교환한다(앱 전용).
     * iOS 앱은 App Store 심사 지침 4.8에 따라 카카오와 함께 애플 로그인도 제공해야 한다.
     *
     * 카카오와 응답 스키마는 같고, 요청만 다르다 — 애플은 액세스 토큰이 아니라 ID 토큰(JWT)을 주고
     * 이름은 최초 인가 1회만 클라이언트에 전달되기 때문이다.
     */
    @Loggable
    @PostMapping("/api/v1/users/social-login/apple/native")
    fun loginWithAppleNativeToken(
        @Valid @RequestBody request: AppleNativeLoginRequest,
        httpRequest: HttpServletRequest,
        response: HttpServletResponse,
    ): ApiResponse<NativeSocialLoginResponse> {
        val result = oAuthFacade.loginWithNativeToken(
            provider = SocialProvider.APPLE,
            credential = NativeSocialCredential(
                token = request.identityToken,
                rawNonce = request.rawNonce,
                name = request.name,
                authorizationCode = request.authorizationCode,
            ),
        )
        result.refreshToken?.let { refreshTokenCookieFactory.addTo(httpRequest, response, it) }

        return ApiResponse.ok(result.response)
    }

    /**
     * App Store 심사용 데모 로그인(앱 전용). 리뷰어는 카카오·애플 인증을 대신 통과할 수 없어서,
     * 설정해 둔 회원 1명만 ID·비밀번호로 들여보낸다. 설정이 비어 있으면 모든 요청을 거부한다.
     *
     * 응답은 네이티브 소셜 로그인과 같다 — 앱이 같은 결말 분기를 그대로 쓰게 하기 위해서다.
     */
    @Loggable
    @PostMapping("/api/v1/users/review-login")
    fun reviewLogin(
        @Valid @RequestBody request: ReviewLoginRequest,
        httpRequest: HttpServletRequest,
        response: HttpServletResponse,
    ): ApiResponse<NativeSocialLoginResponse> {
        val result = oAuthFacade.loginForReview(request)
        result.refreshToken?.let { refreshTokenCookieFactory.addTo(httpRequest, response, it) }

        return ApiResponse.ok(result.response)
    }
}
