package com.ditto.api.quizcomment.notification

import java.time.LocalDateTime
import java.time.LocalTime

/** 답글 푸시를 보내지 않는 밤 시간 21:00~09:00. 이 사이 답글 알림은 09:00 에 푸시한다. */
object QuizCommentQuietHours {

    private val START: LocalTime = LocalTime.of(21, 0)
    private val END: LocalTime = LocalTime.of(9, 0)

    fun contains(at: LocalDateTime): Boolean {
        val time = at.toLocalTime()
        return time >= START || time < END
    }

    fun previousNightStart(morning: LocalDateTime): LocalDateTime = morning.toLocalDate().minusDays(1).atTime(START)
}
