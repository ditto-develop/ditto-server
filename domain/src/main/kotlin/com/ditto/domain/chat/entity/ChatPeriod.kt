package com.ditto.domain.chat.entity

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/**
 * 채팅이 열려 있는 구간. 일반 매칭(1:1·그룹)은 금요일 00:00에 열고 다음 월요일 00:00에 닫는 주말 72시간이다.
 * 재매칭은 주말이 아니라 그다음 주 월~수에 연다([rematchFrom], #401).
 *
 * 구간 계산을 여기 한 곳에 둔다 — 여러 곳에서 각자 계산하면 "그 주말이 언제인가"의 정의가 갈라진다.
 *
 * 1:1 방은 이 구간을 [openedBy]로 당겨 목요일에도 수락 즉시 연다(#399). 그래서 1:1 대화는 72시간보다 길 수 있다.
 */
data class ChatPeriod(
    val opensAt: LocalDateTime,
    val expiresAt: LocalDateTime,
) {
    init {
        require(opensAt < expiresAt) { "채팅 개방 시각은 종료 시각보다 앞서야 합니다: $opensAt ~ $expiresAt" }
    }

    fun isOpenedAt(at: LocalDateTime): Boolean = at >= opensAt

    /**
     * [at]에 곧바로 열리도록 당긴 구간. 이미 열렸으면 그대로 둔다. 닫는 시각은 바꾸지 않는다.
     *
     * 1:1 방이 쓴다 — 목요일에 서로 수락하면 금요일을 기다리지 않고 그 자리에서 대화한다(#399).
     */
    fun openedBy(at: LocalDateTime): ChatPeriod =
        if (isOpenedAt(at)) this else copy(opensAt = at)

    companion object {
        /**
         * 재매칭 방의 대화 구간 — **월 00:00 ~ 목 00:00**(#401). 일반 매칭 방이 쓰는 주말과 겹치지 않는다.
         *
         * [at]이 그 주 월~수면 [at]에 곧바로 열어 그 주 목 00:00에 닫는다. 개방 시각을 월 00:00이 아니라
         * [at]으로 두는 이유는 "열린 지 N시간" 기준 알림(첫 메시지 리마인드)이 실제로 열린 시각을 세야 해서다.
         * 목~일이면 다음 주 월 00:00에 연다.
         *
         * 개방 시각이 [at]보다 앞서지 않고 닫는 시각은 언제나 [at] 뒤라 **이미 닫힌 구간이 나올 수 없다.**
         * 닫힌 구간으로 방을 만들면 `ACTIVE`로 태어난 뒤 곧바로 만료되고, 방이 존재하는 탓에 예약 조회가
         * 완료로 판정해 조용히 유실된다.
         */
        fun rematchFrom(at: LocalDateTime): ChatPeriod {
            val monday = at.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val closesThisWeek = monday.plusDays(REMATCH_DURATION_DAYS).atStartOfDay()
            if (at < closesThisWeek) {
                return ChatPeriod(opensAt = at, expiresAt = closesThisWeek)
            }
            val nextMonday = monday.plusWeeks(1)
            return ChatPeriod(
                opensAt = nextMonday.atStartOfDay(),
                expiresAt = nextMonday.plusDays(REMATCH_DURATION_DAYS).atStartOfDay(),
            )
        }

        /**
         * [at]이 속한 운영 주(월~일)의 주말 구간. 일반 매칭 채팅이 쓴다 — 수락 즉시 대화할 수 있어야 하므로
         * 주말이 이미 시작됐으면 다음 주로 미루지 않고 진행 중인 주말에 합류시킨다(개방 시각이 과거면
         * [isOpenedAt]이 곧바로 참이 된다).
         *
         * **[at]이 주말 도중이면 개방 시각이 과거인 구간을 돌려준다.** 그래서 과거 시각으로 부르면
         * 이미 닫힌 구간이 나올 수 있다 — 방을 만드는 쪽은 만드는 시점으로 불러야 한다.
         */
        fun weekendOf(at: LocalDateTime): ChatPeriod {
            val friday = at.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusDays(FRIDAY_OFFSET_FROM_MONDAY)
            return of(friday)
        }

        /** 특정 금요일로 구간을 만든다. */
        fun of(friday: LocalDate): ChatPeriod {
            require(friday.dayOfWeek == DayOfWeek.FRIDAY) { "채팅 개방일은 금요일이어야 합니다: $friday" }
            return ChatPeriod(
                opensAt = friday.atStartOfDay(),
                expiresAt = friday.plusDays(DURATION_DAYS).atStartOfDay(),
            )
        }

        private const val FRIDAY_OFFSET_FROM_MONDAY = 4L

        /** 금 00:00 ~ 월 00:00 = 72시간 */
        private const val DURATION_DAYS = 3L

        /** 재매칭: 월 00:00 ~ 목 00:00 */
        private const val REMATCH_DURATION_DAYS = 3L
    }
}
