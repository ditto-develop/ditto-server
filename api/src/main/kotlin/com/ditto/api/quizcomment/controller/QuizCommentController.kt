package com.ditto.api.quizcomment.controller

import com.ditto.api.config.auth.MemberPrincipal
import com.ditto.api.quizcomment.dto.CreateQuizCommentRequest
import com.ditto.api.quizcomment.dto.QuizCommentAuthorProfileResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactionCountResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactorGroupResponse
import com.ditto.api.quizcomment.dto.QuizCommentResponse
import com.ditto.api.quizcomment.dto.QuizCommentSummariesResponse
import com.ditto.api.quizcomment.dto.QuizCommentsResponse
import com.ditto.api.quizcomment.facade.QuizCommentFacade
import com.ditto.api.quizcomment.service.QuizCommentAuthorProfileService
import com.ditto.api.quizcomment.service.QuizCommentPage
import com.ditto.api.quizcomment.service.QuizCommentReactionService
import com.ditto.api.quizcomment.service.QuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentTarget
import com.ditto.api.system.ServerTimeProvider
import com.ditto.common.logging.Loggable
import com.ditto.common.response.ApiResponse
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType
import jakarta.validation.Valid
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@Loggable
class QuizCommentController(
    private val quizCommentService: QuizCommentService,
    private val quizCommentReactionService: QuizCommentReactionService,
    private val quizCommentAuthorProfileService: QuizCommentAuthorProfileService,
    private val quizCommentFacade: QuizCommentFacade,
    private val serverTimeProvider: ServerTimeProvider,
) {

    @GetMapping("/api/v1/quiz-history/{quizSetId}/comment-summaries")
    fun getSummaries(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable quizSetId: Long,
    ): ApiResponse<QuizCommentSummariesResponse> =
        ApiResponse.ok(quizCommentService.getSummaries(principal.memberId, quizSetId, serverTimeProvider.now()))

    @GetMapping("/api/v1/quiz-history/{quizSetId}/quizzes/{quizId}/comments")
    fun getComments(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable quizSetId: Long,
        @PathVariable quizId: Long,
        @RequestParam(required = false) cursor: Long?,
        @RequestParam(required = false) size: Int?,
    ): ApiResponse<QuizCommentsResponse> =
        ApiResponse.ok(
            quizCommentService.getComments(
                memberId = principal.memberId,
                quizSetId = quizSetId,
                quizId = quizId,
                page = QuizCommentPage.of(cursor, size),
                now = serverTimeProvider.now(),
            ),
        )

    @PostMapping("/api/v1/quiz-history/{quizSetId}/quizzes/{quizId}/comments")
    fun write(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable quizSetId: Long,
        @PathVariable quizId: Long,
        @Valid @RequestBody request: CreateQuizCommentRequest,
    ): ApiResponse<QuizCommentResponse> =
        ApiResponse.ok(
            quizCommentFacade.write(
                memberId = principal.memberId,
                target = QuizCommentTarget(quizSetId, quizId),
                request = request,
                now = serverTimeProvider.now(),
            ),
        )

    @DeleteMapping("/api/v1/quiz-comments/{commentId}")
    fun delete(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable commentId: Long,
    ): ApiResponse<Unit> {
        quizCommentService.delete(principal.memberId, commentId)
        return ApiResponse.ok(Unit)
    }

    @PutMapping("/api/v1/quiz-comments/{commentId}/reactions/{type}")
    fun react(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable commentId: Long,
        @PathVariable type: QuizCommentReactionType,
    ): ApiResponse<List<QuizCommentReactionCountResponse>> =
        ApiResponse.ok(quizCommentFacade.react(principal.memberId, commentId, type, serverTimeProvider.now()))

    @DeleteMapping("/api/v1/quiz-comments/{commentId}/reactions/{type}")
    fun unreact(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable commentId: Long,
        @PathVariable type: QuizCommentReactionType,
    ): ApiResponse<List<QuizCommentReactionCountResponse>> =
        ApiResponse.ok(quizCommentReactionService.unreact(principal.memberId, commentId, type, serverTimeProvider.now()))

    @GetMapping("/api/v1/quiz-comments/{commentId}/reactions")
    fun getReactors(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable commentId: Long,
    ): ApiResponse<List<QuizCommentReactorGroupResponse>> =
        ApiResponse.ok(quizCommentReactionService.getReactors(principal.memberId, commentId, serverTimeProvider.now()))

    @GetMapping("/api/v1/quiz-comments/{commentId}/author-profile")
    fun getAuthorProfile(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable commentId: Long,
    ): ApiResponse<QuizCommentAuthorProfileResponse> =
        ApiResponse.ok(quizCommentAuthorProfileService.getAuthorProfile(principal.memberId, commentId, serverTimeProvider.now()))
}
