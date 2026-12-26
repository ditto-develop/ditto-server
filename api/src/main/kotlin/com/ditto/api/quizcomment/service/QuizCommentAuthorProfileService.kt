package com.ditto.api.quizcomment.service

import com.ditto.api.intronote.service.IntroNoteService
import com.ditto.api.quizcomment.dto.QuizCommentAuthorProfileResponse
import com.ditto.api.user.service.UserService
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 댓글 작성자 이름을 눌렀을 때의 프로필. 그 댓글을 볼 수 있는 사람만, 댓글이 보이는 동안만 연다. */
@Service
class QuizCommentAuthorProfileService(
    private val quizCommentRepository: QuizCommentRepository,
    private val accessGuard: QuizCommentAccessGuard,
    private val viewerLoader: QuizCommentViewerLoader,
    private val userService: UserService,
    private val introNoteService: IntroNoteService,
) {

    @Transactional(readOnly = true)
    fun getAuthorProfile(memberId: Long, commentId: Long, now: LocalDateTime): QuizCommentAuthorProfileResponse {
        val comment = quizCommentRepository.findById(commentId).orElseThrow { WarnException(ErrorCode.QUIZ_COMMENT_NOT_FOUND) }
        accessGuard.validateQuizSetOpenTo(memberId, comment.quizSetId, now)
        viewerLoader.load(memberId, listOf(comment)).validateNormal(comment)
        return QuizCommentAuthorProfileResponse(
            profile = userService.composePublicProfile(comment.memberId),
            introNotes = introNoteService.composeQuizCommentAuthorPreview(comment.memberId),
        )
    }
}
