package com.ditto.api.quizcomment.dto

import com.ditto.domain.quizcomment.entity.QuizComment
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size

/** requestId 는 앱이 등록 시도마다 만드는 키다. 같은 키로 다시 오면 처음 만든 댓글을 돌려준다. */
data class CreateQuizCommentRequest(
    @field:NotBlank(message = "댓글 내용을 입력해 주세요.")
    val content: String,

    @field:Positive(message = "답글을 달 댓글 ID가 올바르지 않습니다.")
    val parentCommentId: Long? = null,

    @field:Size(max = QuizComment.REQUEST_ID_MAX_LENGTH, message = "요청 키가 너무 깁니다.")
    val requestId: String? = null,
)
