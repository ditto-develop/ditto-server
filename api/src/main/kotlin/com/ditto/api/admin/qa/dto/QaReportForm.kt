package com.ditto.api.admin.qa.dto

import com.ditto.api.userreport.dto.CreateUserReportRequest
import com.ditto.domain.memberreport.entity.MemberReportSource

/**
 * 더미로 신고하기 폼. 직접 넣은 회원 ID 가 목록에서 고른 회원보다 우선한다.
 * 댓글 ID 칸은 접수 위치가 댓글일 때만 보이지만 숨겨져도 값이 넘어오므로 그때만 쓴다.
 */
class QaReportForm(
    val dummyId: Long? = null,
    val listedMemberId: Long? = null,
    val typedMemberId: Long? = null,
    val reasons: List<String> = emptyList(),
    val source: String = "",
    val detail: String? = null,
    val block: Boolean = false,
    val quizCommentId: Long? = null,
) {
    fun toRequestOrNull(): CreateUserReportRequest? {
        val reportedMemberId = typedMemberId ?: listedMemberId ?: return null
        return CreateUserReportRequest(
            reportedMemberId = reportedMemberId,
            reasons = reasons,
            source = source,
            detail = detail?.takeIf { it.isNotBlank() },
            block = block,
            quizCommentId = quizCommentId.takeIf { source == MemberReportSource.QUIZ_COMMENT.code },
        )
    }
}
