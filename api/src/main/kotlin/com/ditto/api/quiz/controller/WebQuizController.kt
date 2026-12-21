package com.ditto.api.quiz.controller

import com.ditto.api.quiz.dto.WebQuizResponse
import com.ditto.api.quiz.service.WebQuizService
import com.ditto.api.system.ServerTimeProvider
import com.ditto.common.logging.Loggable
import com.ditto.common.response.ApiResponse
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@Loggable
class WebQuizController(
    private val webQuizService: WebQuizService,
    private val serverTimeProvider: ServerTimeProvider,
) {
    /** 월요일 00:00 에 공개 대상이 바뀌어 지난 응답이 캐시에 남으면 안 된다. 오류 응답에도 걸리게 헤더를 먼저 단다. */
    @GetMapping("/api/v1/web-quiz/current")
    fun getCurrent(response: HttpServletResponse): ApiResponse<WebQuizResponse> {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().headerValue)
        return ApiResponse.ok(webQuizService.getCurrent(serverTimeProvider.now()))
    }
}
