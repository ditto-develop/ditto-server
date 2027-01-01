package com.ditto.api.admin.report.dto

/** 회원 한 명이 받은 신고와 보낸 신고. */
class MemberReportsView(
    val receivedReports: List<ReportListItem>,
    val filedReports: List<ReportListItem>,
) {
    val pendingReceivedCount: Int = receivedReports.count { it.received }
}
