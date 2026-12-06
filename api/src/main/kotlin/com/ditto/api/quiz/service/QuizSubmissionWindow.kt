package com.ditto.api.quiz.service

import com.ditto.api.match.SecretMatchingSchedule
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.entity.QuizSet
import java.time.LocalDateTime

/** 퀴즈셋에 지금 답을 낼 수 있는 구간. LATE·RECORD_ONLY 는 시크릿 매칭 플래그가 켜져 있을 때 활성 1:1 셋만이다. */
enum class QuizSubmissionWindow {
    /** 셋의 응답 기간(startDate~endDate) */
    REGULAR,

    /** 응답 마감 뒤 토 20:00 전. 시크릿 매칭이 켜져 있을 때 활성 1:1 셋만 */
    LATE,

    /** 토 20:00 부터 그 주 일요일까지. 답은 받지만 남은 라운드가 없어 매칭되지 않고 퀴즈 기록에만 남는다(ADR 0061) */
    RECORD_ONLY,

    /** 시작 전, 비활성 셋, 늦은 응시가 없는 셋의 마감 뒤, 다음 주 */
    OUTSIDE,
    ;

    companion object {
        fun of(quizSet: QuizSet, now: LocalDateTime, lateSubmissionEnabled: Boolean): QuizSubmissionWindow {
            if (!quizSet.isActive || now < quizSet.startDate) return OUTSIDE
            if (now <= quizSet.endDate) return REGULAR
            if (!lateSubmissionEnabled || quizSet.matchingType != MatchingType.ONE_TO_ONE) return OUTSIDE

            val week = quizSet.operationWeek
            if (now < SecretMatchingSchedule.lateSubmissionClosesAt(week)) return LATE
            if (now in week.dateTimeRange) return RECORD_ONLY
            return OUTSIDE
        }
    }
}
