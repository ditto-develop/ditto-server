package com.ditto.api.quizcomment.controller

import com.ditto.api.config.auth.MemberPrincipal
import com.ditto.api.quizcomment.dto.MyQuizCommentsResponse
import com.ditto.api.quizcomment.dto.QuizCommentNewActivityCountResponse
import com.ditto.api.quizcomment.facade.QuizCommentFacade
import com.ditto.api.quizcomment.service.MyQuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentPage
import com.ditto.common.logging.Loggable
import com.ditto.common.response.ApiResponse
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 내 댓글 화면과 기록 탭 새 반응 점. */
@RestController
@Loggable
class MyQuizCommentController(
    private val myQuizCommentService: MyQuizCommentService,
    private val quizCommentFacade: QuizCommentFacade,
) {

    @GetMapping("/api/v1/users/me/quiz-comments")
    fun getMyComments(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @RequestParam(required = false, defaultValue = "0") page: Int,
        @RequestParam(required = false) size: Int?,
    ): ApiResponse<MyQuizCommentsResponse> =
        ApiResponse.ok(
            myQuizCommentService.getMyComments(principal.memberId, page.coerceAtLeast(0), QuizCommentPage.coerceSize(size)),
        )

    @GetMapping("/api/v1/users/me/quiz-comments/new-reaction-count")
    fun countNewActivities(
        @AuthenticationPrincipal principal: MemberPrincipal,
    ): ApiResponse<QuizCommentNewActivityCountResponse> =
        ApiResponse.ok(myQuizCommentService.countNewActivities(principal.memberId))

    @PutMapping("/api/v1/users/me/quiz-comments/seen")
    fun markAllSeen(
        @AuthenticationPrincipal principal: MemberPrincipal,
    ): ApiResponse<Unit> {
        quizCommentFacade.markAllSeen(principal.memberId)
        return ApiResponse.ok(Unit)
    }

    @PutMapping("/api/v1/quiz-comments/{commentId}/seen")
    fun markSeen(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable commentId: Long,
    ): ApiResponse<Unit> {
        quizCommentFacade.markSeen(principal.memberId, commentId)
        return ApiResponse.ok(Unit)
    }
}
