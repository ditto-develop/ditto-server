package com.ditto.api.rematch

import com.ditto.api.chat.service.ChatRoomEndService
import com.ditto.api.rematch.service.RematchChatRoomOpener
import com.ditto.api.support.IntegrationTest
import com.ditto.domain.chat.entity.ChatRoomStatus
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.repository.ChatRoomMemberRepository
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.Member
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.notification.entity.NotificationType
import com.ditto.domain.notification.repository.NotificationRepository
import com.ditto.domain.rematch.RematchFixture
import com.ditto.domain.rematch.entity.Rematch
import com.ditto.domain.rematch.repository.RematchRepository
import com.ditto.domain.system.OperationWeek
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalDateTime
import javax.sql.DataSource

// 성사 주(2026-03-09 월 ~ 03-15 일)의 재매칭 대화 구간은 월 00:00 ~ 목 00:00 이다(#401).
private val MATCH_WEEK = LocalDate.of(2026, 3, 9)
private val MATCHED_ON_MONDAY = LocalDateTime.of(2026, 3, 9, 10, 0)

/** 성사 직후. 예약이 곧바로 도는 정상 경로다. */
private val JUST_AFTER_MATCH = LocalDateTime.of(2026, 3, 9, 10, 1)
private const val MEMBER_A = 1L
private const val MEMBER_B = 2L

class RematchChatRoomOpenerTest(
    private val rematchChatRoomOpener: RematchChatRoomOpener,
    private val memberRepository: MemberRepository,
    private val rematchRepository: RematchRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val chatRoomMemberRepository: ChatRoomMemberRepository,
    private val chatRoomEndService: ChatRoomEndService,
    private val notificationRepository: NotificationRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    /** 양쪽이 서로를 선택해 MATCHED 가 된 쌍. 성사 시각은 [matchedAt] 이다. */
    fun saveMatchedRematch(
        memberA: Long = MEMBER_A,
        memberB: Long = MEMBER_B,
        matchedAt: LocalDateTime = MATCHED_ON_MONDAY,
        sourceGroupMatchId: Long = 1L,
    ): Rematch {
        val rematch = RematchFixture.create(
            sourceGroupMatchId = sourceGroupMatchId,
            memberIdA = memberA,
            memberIdB = memberB,
            week = OperationWeek(MATCH_WEEK),
        )
        rematch.submitWants(memberA, wants = true, now = matchedAt)
        rematch.submitWants(memberB, wants = true, now = matchedAt)
        return rematchRepository.save(rematch)
    }

    "성사된 재매칭에 방을 예약한다" - {
        "참여자 두 명이 담긴 REMATCH 방이 생긴다" {
            val rematch = saveMatchedRematch()

            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH) shouldBe 1

            val room = chatRoomRepository.findAll().single()
            room.sourceType shouldBe ChatRoomType.REMATCH
            room.sourceId shouldBe rematch.id
            chatRoomMemberRepository.findByRoomIdIn(listOf(room.id))
                .map { it.memberId }.toSet() shouldBe setOf(MEMBER_A, MEMBER_B)
        }

        "월~수에 성사되면 곧바로 열려 그 주 목요일 00:00 에 닫힌다" {
            saveMatchedRematch(matchedAt = MATCHED_ON_MONDAY)

            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH)

            val room = chatRoomRepository.findAll().single()
            room.status shouldBe ChatRoomStatus.ACTIVE
            room.opensAt shouldBe JUST_AFTER_MATCH
            room.expiresAt shouldBe LocalDateTime.of(2026, 3, 12, 0, 0)
        }

        "목~일에 성사되면 다음 월요일 00:00 에 열린다" {
            val onSaturday = LocalDateTime.of(2026, 3, 14, 20, 0)
            saveMatchedRematch(matchedAt = onSaturday)

            rematchChatRoomOpener.openMissing(now = onSaturday.plusMinutes(1)) shouldBe 1

            val room = chatRoomRepository.findAll().single()
            room.status shouldBe ChatRoomStatus.SCHEDULED
            room.opensAt shouldBe LocalDateTime.of(2026, 3, 16, 0, 0)
            room.expiresAt shouldBe LocalDateTime.of(2026, 3, 19, 0, 0)
        }

        // 수요일 밤 성사가 목요일 00:00 이 지나 예약되면 그 주 구간은 닫혔다. 닫힌 구간에 방을 만들면
        // ACTIVE 로 태어난 뒤 곧바로 만료되고, 방이 존재하는 탓에 예약 조회가 완료로 판정해 조용히 유실된다.
        "수요일 끝에 성사돼도 닫힌 구간에 방을 만들지 않는다" {
            saveMatchedRematch(matchedAt = LocalDateTime.of(2026, 3, 11, 23, 59, 40))

            rematchChatRoomOpener.openMissing(now = LocalDateTime.of(2026, 3, 12, 0, 0)) shouldBe 1

            val room = chatRoomRepository.findAll().single()
            room.opensAt shouldBe LocalDateTime.of(2026, 3, 16, 0, 0)
            room.expiresAt shouldBe LocalDateTime.of(2026, 3, 19, 0, 0)
        }

        // 예약이 밀려 성사 주의 구간마저 지났다면, 열 수 있는 가장 이른 구간으로 간다.
        "예약이 밀려 성사 주의 구간이 지났으면 다음 월요일에 열린다" {
            saveMatchedRematch(matchedAt = MATCHED_ON_MONDAY)

            rematchChatRoomOpener.openMissing(now = LocalDateTime.of(2026, 3, 13, 9, 0)) shouldBe 1

            chatRoomRepository.findAll().single().opensAt shouldBe LocalDateTime.of(2026, 3, 16, 0, 0)
        }

        "양쪽에 상대 닉네임으로 성사를 알린다" {
            val memberA = memberRepository.save(MemberFixture.create(nickname = "가나", status = MemberStatus.ACTIVE))
            val memberB = memberRepository.save(MemberFixture.create(nickname = "다라", status = MemberStatus.ACTIVE))
            saveMatchedRematch(memberA = memberA.id, memberB = memberB.id)

            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH)

            val bodiesByMemberId = notificationRepository.findAll()
                .filter { it.type == NotificationType.REMATCH_MATCHED }
                .associate { it.memberId to it.body }
            bodiesByMemberId shouldBe mapOf(
                memberA.id to "다라님과 대화방이 다시 열렸어요. 수요일 자정까지예요.",
                memberB.id to "가나님과 대화방이 다시 열렸어요. 수요일 자정까지예요.",
            )
        }

        // 목~일 성사면 방은 월요일에 열린다. 그때 '채팅방 오픈' 알림이 따로 나가므로 성사 알림은 열리는 날을 알린다.
        "목~일 성사면 월요일에 열린다고 알린다" {
            val memberA = memberRepository.save(MemberFixture.create(nickname = "가나", status = MemberStatus.ACTIVE))
            val memberB = memberRepository.save(MemberFixture.create(nickname = "다라", status = MemberStatus.ACTIVE))
            val onFriday = LocalDateTime.of(2026, 3, 13, 10, 0)
            saveMatchedRematch(memberA = memberA.id, memberB = memberB.id, matchedAt = onFriday)

            rematchChatRoomOpener.openMissing(onFriday.plusMinutes(1))

            notificationRepository.findAll()
                .filter { it.type == NotificationType.REMATCH_MATCHED }
                .associate { it.memberId to it.body } shouldBe mapOf(
                memberA.id to "다라님과의 대화방은 월요일에 열려요.",
                memberB.id to "가나님과의 대화방은 월요일에 열려요.",
            )
        }

        // QA 시각 오버라이드: 성사는 서버 시각(월요일)으로 기록되지만 실제 시각은 다른 요일일 수 있다.
        // 바로 열지와 문구를 서버 시각으로 정해야 같은 주기의 개방(openDue, 서버 시각)과 어긋나지 않는다.
        "서버 시각이 구간 안이면 실제 시각과 무관하게 바로 열렸다고 알린다" {
            val memberA = memberRepository.save(MemberFixture.create(nickname = "가나", status = MemberStatus.ACTIVE))
            val memberB = memberRepository.save(MemberFixture.create(nickname = "다라", status = MemberStatus.ACTIVE))
            saveMatchedRematch(memberA = memberA.id, memberB = memberB.id, matchedAt = MATCHED_ON_MONDAY)
            val realSaturday = LocalDateTime.of(2026, 3, 7, 10, 0)

            rematchChatRoomOpener.openMissing(now = realSaturday, serverNow = JUST_AFTER_MATCH)

            chatRoomRepository.findAll().single().status shouldBe ChatRoomStatus.ACTIVE
            notificationRepository.findAll()
                .filter { it.type == NotificationType.REMATCH_MATCHED }
                .map { it.body }.toSet() shouldBe setOf(
                "다라님과 대화방이 다시 열렸어요. 수요일 자정까지예요.",
                "가나님과 대화방이 다시 열렸어요. 수요일 자정까지예요.",
            )
        }

        // 방이 곧 처리 완료 기록이라 별도 표시가 없다 — 조회가 다시 집어오지 않는지로 확인한다.
        "다시 불러도 방이 늘지 않는다(멱등)" {
            saveMatchedRematch()

            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH) shouldBe 1
            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH) shouldBe 0

            chatRoomRepository.findAll().size shouldBe 1
        }
    }

    "예약 대상이 아닌 것" - {
        "성사되지 않은 쌍에는 방을 만들지 않는다" {
            rematchRepository.save(RematchFixture.create(memberIdA = MEMBER_A, memberIdB = MEMBER_B))

            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH) shouldBe 0

            chatRoomRepository.findAll().size shouldBe 0
        }

        // 한쪽이 거절하면 CANCELLED 가 된다.
        "상호 선택이 아니면 방을 만들지 않는다" {
            val rematch = RematchFixture.create(memberIdA = MEMBER_A, memberIdB = MEMBER_B)
            rematch.submitWants(MEMBER_A, wants = true, now = MATCHED_ON_MONDAY)
            rematch.submitWants(MEMBER_B, wants = false, now = MATCHED_ON_MONDAY)
            rematchRepository.save(rematch)

            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH) shouldBe 0

            chatRoomRepository.findAll().size shouldBe 0
        }
    }

    "탈퇴자가 섞인 쌍" - {
        // 탈퇴는 미성사 쌍을 취소해 이 경로를 막지만, 탈퇴 가드가 읽은 뒤 상대가 제출해 성사시키는
        // 좁은 창이 남는다. 방을 만들면 남은 한쪽이 아무도 없는 방에 들어간다.
        "한쪽이 탈퇴했으면 방을 만들지 않는다" {
            val left = memberRepository.save(Member(nickname = "탈퇴한상대").apply { activate() })
            val staying = memberRepository.save(Member(nickname = "남은회원").apply { activate() })
            saveMatchedRematch(memberA = left.id, memberB = staying.id)
            left.leave(reason = "etc", now = MATCHED_ON_MONDAY)
            memberRepository.save(left)

            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH) shouldBe 0

            chatRoomRepository.findAll().size shouldBe 0
        }
    }

    "종료된 방" - {
        // 종료로 예약이 되살아나면 같은 쌍의 방이 다시 열린다. 조회는 "방이 있는가"만 보므로
        // 종료 여부와 무관하게 걸러져야 한다.
        "종료된 뒤에도 다시 예약되지 않는다" {
            saveMatchedRematch()
            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH)
            chatRoomEndService.endExpired(LocalDateTime.of(2026, 3, 16, 0, 0))
            chatRoomRepository.findAll().single().status shouldBe ChatRoomStatus.ENDED

            rematchChatRoomOpener.openMissing(JUST_AFTER_MATCH) shouldBe 0

            chatRoomRepository.findAll().size shouldBe 1
        }
    }
})
