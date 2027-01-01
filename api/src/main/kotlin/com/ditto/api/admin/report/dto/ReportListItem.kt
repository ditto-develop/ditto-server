package com.ditto.api.admin.report.dto

import com.ditto.api.admin.dummy.DummyMarker
import java.time.LocalDateTime

/** 회원 한 명이 받은 신고와 한 신고. */
class MemberReportsView(
    val received: List<ReportListItem>,
    val filed: List<ReportListItem>,
)

/** 신고 검토 목록과 회원 상세 신고 표의 한 행. */
data class ReportListItem(
    val id: Long,
    /** 선택한 사유 전부, 심각한 순. */
    val reasonDescriptions: List<String>,
    val isSevere: Boolean,
    val reporterId: Long,
    val reporterNickname: String,
    val reportedMemberId: Long,
    val reportedNickname: String,
    val statusDescription: String,
    val received: Boolean,
    val createdAt: LocalDateTime,
    val elapsedText: String,
    val overdue: Boolean,
    val isQuizCommentReport: Boolean = false,
) {
    val isReportedByQaDummy: Boolean = DummyMarker.isDummy(reporterNickname)
}
