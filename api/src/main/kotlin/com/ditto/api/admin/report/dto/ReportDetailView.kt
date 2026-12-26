package com.ditto.api.admin.report.dto

import com.ditto.api.admin.dummy.DummyMarker
import com.ditto.domain.member.entity.MemberStatus
import java.time.LocalDateTime

/** 신고 검토 상세 — 한 화면에서 판단에 필요한 모든 정보를 담는다. */
data class ReportDetailView(
    val id: Long,
    /** 선택한 사유 전부, 심각한 순. */
    val reasonDescriptions: List<String>,
    /** 선택한 사유 중 하나라도 심각 사유인가. */
    val isSevere: Boolean,
    /** 선택한 사유별 대응 안내, 사유와 같은 순서. */
    val guidelines: List<String>,
    val sourceDescription: String,
    val detail: String?,
    val createdAt: LocalDateTime,
    val elapsedText: String,
    val overdue: Boolean,
    val received: Boolean,
    val reporter: ReporterSummary,
    val reported: ReportedSummary,
    val imageUrls: List<String>,
    val review: ReviewSummary?,
    /** 퀴즈 결과 댓글 신고일 때만 있다. */
    val reportedComment: ReportedCommentView? = null,
)

/** content 는 신고 시점 원문이라 작성자가 지운 뒤에도 남는다. */
data class ReportedCommentView(
    val commentId: Long,
    val content: String,
    val isHidden: Boolean,
    val isDeleted: Boolean,
    val reportCount: Long,
) {
    val isShownToMembers: Boolean
        get() = !isHidden && !isDeleted
}

/** 신고자 요약 — 허위 신고 이력 판단용. */
data class ReporterSummary(
    val memberId: Long,
    val nickname: String,
    val totalReportCount: Long,
    val abusiveRejectedCount: Long,
) {
    val isQaDummy: Boolean = DummyMarker.isDummy(nickname)
}

/** 피신고자 요약 — 제재 수위 판단용. */
data class ReportedSummary(
    val memberId: Long,
    val nickname: String,
    /** 회원 행이 이미 지워졌으면 null. 화면은 탈퇴로 보여 준다. */
    val memberStatus: MemberStatus?,
    val recommendedStrike: Long,
    val sanctions: List<SanctionHistoryItem>,
)

/** 제재 이력의 한 행. */
data class SanctionHistoryItem(
    val levelDescription: String,
    val originDescription: String,
    val statusDescription: String,
    val startsAt: LocalDateTime,
    val endsAt: LocalDateTime?,
    val creatorName: String,
    val note: String?,
)

/** 검토 완료 정보 (RECEIVED면 null). */
data class ReviewSummary(
    val statusDescription: String,
    /** 허위 신고로 기각했으면 신고자를 따로 제재해야 해서 화면이 안내를 남긴다. */
    val rejectedAsFalseReport: Boolean,
    val reviewerName: String?,
    val reviewedAt: LocalDateTime?,
    val note: String?,
)
