package com.ditto.api.quizcomment.dto

import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import com.ditto.domain.quiz.entity.MatchingType
import java.time.LocalDateTime

/** 내가 쓴 댓글·답글. 새 반응이 있는 것을 먼저(최근 반응순), 나머지는 최근에 쓴 순이다. */
data class MyQuizCommentsResponse(
    val comments: List<MyQuizCommentResponse>,
    val hasNext: Boolean,
)

/** 같은 대화에 내 댓글이 여러 개면 답글 수·최근 답글·새 반응 수는 모두 같은 값을 보인다. */
data class MyQuizCommentResponse(
    val commentId: Long,
    val parentCommentId: Long?,
    val parentAuthorNickname: String?,
    val quizSetId: Long,
    val year: Int,
    val month: Int,
    val week: Int,
    val matchingType: MatchingType,
    val quizId: Long,
    val question: String,
    val myChoice: QuizCommentChoiceResponse?,
    val status: QuizCommentDisplayStatus,
    val content: String?,
    val createdAt: LocalDateTime,
    val replyCount: Int,
    val latestReply: QuizCommentLatestReplyResponse?,
    val reactions: List<QuizCommentReactionCountResponse>,
    val newReplyCount: Int,
    val newReactionCount: Int,
)

data class QuizCommentLatestReplyResponse(
    val commentId: Long,
    val nickname: String,
    val content: String,
    val createdAt: LocalDateTime,
)

/** 기록 탭 점. 확인하지 않은 답글과 공감의 합이다. */
data class QuizCommentNewActivityCountResponse(
    val count: Int,
)
