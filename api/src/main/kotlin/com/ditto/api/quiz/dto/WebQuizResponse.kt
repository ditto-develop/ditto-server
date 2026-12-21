package com.ditto.api.quiz.dto

import java.time.LocalDate
import java.time.LocalDateTime

/** 공개할 셋이 없으면 quizSet 이 null 이다. */
data class WebQuizResponse(
    /** 요일 안내용 서버 시각(KST, 어드민 시각 오버라이드 포함) */
    val serverTime: LocalDateTime,
    val quizSet: WebQuizSetResponse?,
)

data class WebQuizSetResponse(
    val weekStartedOn: LocalDate,
    /** 표시 순서 */
    val quizzes: List<WebQuizQuestionResponse>,
)

data class WebQuizQuestionResponse(
    val id: Long,
    val question: String,
    /** 표시 순서 */
    val choices: List<WebQuizChoiceResponse>,
)

data class WebQuizChoiceResponse(
    val id: Long,
    val content: String,
    val ratio: Double,
)
