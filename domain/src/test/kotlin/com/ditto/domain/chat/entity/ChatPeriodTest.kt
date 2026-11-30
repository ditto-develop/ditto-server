package com.ditto.domain.chat.entity

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 순수 계산이라 통합 테스트가 아닌 단위 테스트로 둔다.
 * 기준 주: 2026-03-09(월) ~ 2026-03-15(일), 금요일은 2026-03-13.
 */
class ChatPeriodTest : FreeSpec({

    "weekendOf" - {
        "주중 어느 날이든 그 주 금요일 00:00 ~ 월요일 00:00 을 가리킨다" {
            listOf(
                LocalDateTime.of(2026, 3, 9, 0, 0),
                LocalDateTime.of(2026, 3, 11, 9, 30),
                LocalDateTime.of(2026, 3, 15, 23, 59),
            ).forEach { at ->
                val period = ChatPeriod.weekendOf(at)

                period.opensAt shouldBe LocalDateTime.of(2026, 3, 13, 0, 0)
                period.expiresAt shouldBe LocalDateTime.of(2026, 3, 16, 0, 0)
            }
        }

        "주말이 이미 시작된 뒤에 만들어도 다음 주로 미루지 않는다" {
            val saturday = LocalDateTime.of(2026, 3, 14, 15, 0)

            val period = ChatPeriod.weekendOf(saturday)

            period.opensAt shouldBe LocalDateTime.of(2026, 3, 13, 0, 0)
            period.isOpenedAt(saturday) shouldBe true
        }

        "구간 길이는 72시간이다" {
            val period = ChatPeriod.weekendOf(LocalDateTime.of(2026, 3, 11, 9, 0))

            java.time.Duration.between(period.opensAt, period.expiresAt).toHours() shouldBe 72
        }
    }

    // 재매칭 대화 구간(#401) — 2026-03-09(월) ~ 03-12(목) 00:00 이 그 주의 구간이다.
    "rematchFrom" - {
        "월~수면 그 자리에서 열고 그 주 목요일 00:00 에 닫는다" {
            listOf(
                LocalDateTime.of(2026, 3, 9, 0, 0),
                LocalDateTime.of(2026, 3, 10, 15, 0),
                LocalDateTime.of(2026, 3, 11, 23, 59, 59),
            ).forEach { at ->
                val period = ChatPeriod.rematchFrom(at)

                period.opensAt shouldBe at
                period.expiresAt shouldBe LocalDateTime.of(2026, 3, 12, 0, 0)
                period.isOpenedAt(at) shouldBe true
            }
        }

        "목~일이면 다음 주 월요일 00:00 에 열어 목요일 00:00 에 닫는다" {
            listOf(
                LocalDateTime.of(2026, 3, 12, 0, 0),
                LocalDateTime.of(2026, 3, 13, 12, 0),
                LocalDateTime.of(2026, 3, 15, 23, 59, 59),
            ).forEach { at ->
                val period = ChatPeriod.rematchFrom(at)

                period.opensAt shouldBe LocalDateTime.of(2026, 3, 16, 0, 0)
                period.expiresAt shouldBe LocalDateTime.of(2026, 3, 19, 0, 0)
                period.isOpenedAt(at) shouldBe false
            }
        }

        // 닫힌 구간으로 방을 만들면 ACTIVE 로 태어난 뒤 만료 스케줄러가 곧바로 끝내고, 예약 조회가 완료로 판정해 유실된다.
        "돌려주는 구간은 언제나 기준 시각 뒤에 닫힌다" {
            listOf(
                LocalDateTime.of(2026, 3, 9, 0, 0),
                LocalDateTime.of(2026, 3, 11, 23, 59, 59),
                LocalDateTime.of(2026, 3, 12, 0, 0),
                LocalDateTime.of(2026, 3, 15, 23, 59, 59),
                LocalDateTime.of(2026, 3, 16, 0, 0),
            ).forEach { at ->
                val period = ChatPeriod.rematchFrom(at)

                (period.opensAt >= at) shouldBe true
                (period.expiresAt > at) shouldBe true
            }
        }
    }

    "isOpenedAt" - {
        "개방 시각 전이면 아직 열리지 않았다" {
            val period = ChatPeriod.weekendOf(LocalDateTime.of(2026, 3, 11, 9, 0))

            period.isOpenedAt(LocalDateTime.of(2026, 3, 12, 23, 59)) shouldBe false
            period.isOpenedAt(LocalDateTime.of(2026, 3, 13, 0, 0)) shouldBe true
        }
    }

    "openedBy" - {
        "개방 전이면 개방 시각만 그 시각으로 당기고 닫는 시각은 둔다" {
            val thursday = LocalDateTime.of(2026, 3, 12, 9, 0)

            val period = ChatPeriod.weekendOf(thursday).openedBy(thursday)

            period.opensAt shouldBe thursday
            period.expiresAt shouldBe LocalDateTime.of(2026, 3, 16, 0, 0)
        }

        "이미 열렸으면 그대로 둔다" {
            val saturday = LocalDateTime.of(2026, 3, 14, 9, 0)
            val weekend = ChatPeriod.weekendOf(saturday)

            weekend.openedBy(saturday) shouldBe weekend
        }
    }

    "of" - {
        "금요일이 아닌 날짜는 거부한다" {
            shouldThrow<IllegalArgumentException> {
                ChatPeriod.of(LocalDate.of(2026, 3, 12))
            }
        }

        "개방 시각이 종료 시각보다 늦으면 거부한다" {
            shouldThrow<IllegalArgumentException> {
                ChatPeriod(
                    opensAt = LocalDateTime.of(2026, 3, 16, 0, 0),
                    expiresAt = LocalDateTime.of(2026, 3, 13, 0, 0),
                )
            }
        }
    }
})
