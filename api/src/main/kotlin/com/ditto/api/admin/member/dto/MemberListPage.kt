package com.ditto.api.admin.member.dto

/** 회원 전체 목록의 한 쪽. nextCursor 가 null 이면 마지막 쪽이다. */
class MemberListPage(
    val rows: List<MemberListRow>,
    val nextCursor: Long?,
)

class MemberListRow(
    val member: MemberSummary,
    val receivedRating: AverageRating,
    val receivedReportCount: Int,
    val pendingReportCount: Int,
    val strikeCount: Int,
)
