package com.ditto.domain.memberreport.entity

/** 신고한 퀴즈 결과 댓글과 신고 시점의 원문. 작성자가 나중에 지워도 원문이 신고 행에 남는다. */
data class ReportedQuizComment(
    val commentId: Long,
    val content: String,
)
