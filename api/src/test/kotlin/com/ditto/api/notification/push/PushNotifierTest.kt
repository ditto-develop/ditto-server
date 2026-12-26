package com.ditto.api.notification.push

import com.ditto.api.notification.deeplink.NotificationDeepLinks
import com.ditto.domain.chat.ChatRoomFixture
import com.ditto.domain.chat.ChatRoomMemberFixture
import com.ditto.domain.chat.entity.ChatRoom
import com.ditto.domain.chat.entity.ChatRoomMember
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.repository.ChatRoomMemberRepository
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.member.entity.MemberNotificationSetting
import com.ditto.domain.member.repository.MemberNotificationSettingRepository
import com.ditto.domain.notification.MemberDeviceFixture
import com.ditto.domain.notification.NotificationFixture
import com.ditto.domain.notification.SystemNoticeFixture
import com.ditto.domain.notification.entity.NotificationType
import com.ditto.domain.notification.entity.PushSendHistory
import com.ditto.domain.notification.entity.PushSkipReason
import com.ditto.domain.notification.entity.SystemNotice
import com.ditto.domain.notification.repository.MemberDeviceRepository
import com.ditto.domain.notification.repository.NotificationRepository
import com.ditto.domain.notification.repository.PushSendHistoryRepository
import com.ditto.domain.notification.repository.SystemNoticeRepository
import com.ditto.domain.quiz.QuizSetFixture
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.entity.QuizSet
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.rematch.RematchFixture
import com.ditto.domain.rematch.entity.Rematch
import com.ditto.domain.rematch.repository.RematchRepository
import com.ditto.infrastructure.fcm.PushMessage
import com.ditto.infrastructure.fcm.PushSendResult
import com.ditto.infrastructure.fcm.PushSender
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.Duration
import java.time.LocalDateTime
import java.util.Optional

private const val MEMBER_ID = 1L
private val MUTED_AT = LocalDateTime.of(2026, 9, 25, 12, 0)

/** 알림 한 행이 어떤 푸시가 되는지. 발송은 [PushSender] mock 으로 끊는다. */
class PushNotifierTest : FreeSpec({

    data class Fixture(
        val notifier: PushNotifier,
        val pushSender: PushSender,
        val cleaner: PushDeadDeviceCleaner,
        val chatRoomRepository: ChatRoomRepository,
        val savedHistories: List<PushSendHistory>,
        val historyRepository: PushSendHistoryRepository,
    )

    fun fixture(
        setting: MemberNotificationSetting? = null,
        deviceTokens: List<String> = listOf("token-1"),
        room: ChatRoom? = null,
        rematch: Rematch? = null,
        quizSet: QuizSet? = null,
        systemNotice: SystemNotice? = null,
        unreadCount: Long = 3L,
        roomMembers: List<ChatRoomMember> = emptyList(),
        historySaveFails: Boolean = false,
        deviceLookupFailsFor: Long? = null,
    ): Fixture {
        val settingRepository = mockk<MemberNotificationSettingRepository> {
            every { findByMemberId(any()) } returns setting
        }
        val deviceRepository = mockk<MemberDeviceRepository> {
            every { findAllByMemberId(any()) } answers {
                if (firstArg<Long>() == deviceLookupFailsFor) throw RuntimeException("db down")
                deviceTokens.map { MemberDeviceFixture.create(memberId = firstArg(), token = it) }
            }
        }
        val notificationRepository = mockk<NotificationRepository> {
            every { countUnread(any(), any()) } returns unreadCount
        }
        val chatRoomRepository = mockk<ChatRoomRepository> {
            every { findById(any()) } returns Optional.ofNullable(room)
        }
        val rematchRepository = mockk<RematchRepository> {
            every { findById(any()) } returns Optional.ofNullable(rematch)
        }
        val quizSetRepository = mockk<QuizSetRepository> {
            every { findById(any()) } returns Optional.ofNullable(quizSet)
        }
        val systemNoticeRepository = mockk<SystemNoticeRepository> {
            every { findById(any()) } returns Optional.ofNullable(systemNotice)
        }
        val chatRoomMemberRepository = mockk<ChatRoomMemberRepository> {
            every { findByRoomId(any()) } returns roomMembers
        }
        val cleaner = mockk<PushDeadDeviceCleaner>(relaxed = true)
        val savedHistories = mutableListOf<PushSendHistory>()
        val historyRepository = mockk<PushSendHistoryRepository> {
            every { saveAll(any<List<PushSendHistory>>()) } answers {
                if (historySaveFails) throw RuntimeException("db down")
                firstArg<List<PushSendHistory>>().also { savedHistories.addAll(it) }
            }
        }
        val pushSender = mockk<PushSender>(relaxed = true)
        val notifier = PushNotifier(
            memberNotificationSettingRepository = settingRepository,
            memberDeviceRepository = deviceRepository,
            notificationRepository = notificationRepository,
            chatRoomMemberRepository = chatRoomMemberRepository,
            notificationDeepLinks = NotificationDeepLinks(
                chatRoomRepository,
                quizSetRepository,
                rematchRepository,
                systemNoticeRepository,
                mockk(),
            ),
            pushDeadDeviceCleaner = cleaner,
            pushSendHistoryRepository = historyRepository,
            pushSender = pushSender,
        )
        return Fixture(notifier, pushSender, cleaner, chatRoomRepository, savedHistories, historyRepository)
    }

    fun notification(
        type: NotificationType,
        targetId: Long? = 100L,
        memberId: Long = MEMBER_ID,
        id: Long = 8821L,
    ) = NotificationFixture.create(memberId = memberId, type = type, targetId = targetId, id = id)

    "방별 알림 끄기" - {
        "이 방 알림을 끈 회원에게는 채팅 푸시가 나가지 않고, 켠 회원에게는 나간다" {
            val otherId = MEMBER_ID + 1
            val muted = ChatRoomMemberFixture.create(roomId = 100L, memberId = MEMBER_ID).apply { mute(MUTED_AT) }
            val listening = ChatRoomMemberFixture.create(roomId = 100L, memberId = otherId)
            val (notifier, pushSender, _, _) = fixture(room = ChatRoomFixture.personal(), roomMembers = listOf(muted, listening))

            notifier.pushAll(
                listOf(
                    notification(NotificationType.CHAT_MESSAGE, memberId = MEMBER_ID),
                    notification(NotificationType.CHAT_MESSAGE, memberId = otherId, id = 8822L),
                ),
            )

            verify(exactly = 1) { pushSender.send(any(), any()) }
        }

        "매칭 카테고리 알림(평가 요청)은 방 알림을 꺼도 나간다" {
            val muted = ChatRoomMemberFixture.create(roomId = 100L, memberId = MEMBER_ID).apply { mute(MUTED_AT) }
            val (notifier, pushSender, _, _) = fixture(room = ChatRoomFixture.personal(), roomMembers = listOf(muted))

            notifier.pushAll(listOf(notification(NotificationType.REVIEW_REQUEST)))

            verify(exactly = 1) { pushSender.send(any(), any()) }
        }
    }

    "토글 게이트" - {
        "채팅 알림을 끈 회원에게는 CHAT 푸시가 나가지 않는다" {
            val (notifier, pushSender, _, _) = fixture(
                setting = MemberNotificationSetting(memberId = MEMBER_ID, matching = true, chat = false, marketing = false),
            )

            notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))

            verify(exactly = 0) { pushSender.send(any(), any()) }
        }

        "설정 행이 없으면 기본값으로 판단한다 — 매칭·채팅은 기본 수신이라 나간다" {
            val (notifier, pushSender, _, _) = fixture(setting = null, room = ChatRoomFixture.personal())

            notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))

            verify(exactly = 1) { pushSender.send(any(), any()) }
        }

        "SYSTEM 은 마케팅 토글이 꺼져 있어도 나간다 — 공지는 마케팅 동의와 다른 개념이다" {
            val (notifier, pushSender, _, _) = fixture(
                setting = MemberNotificationSetting(memberId = MEMBER_ID, matching = false, chat = false, marketing = false),
            )

            notifier.pushAll(listOf(notification(NotificationType.SYSTEM_NOTICE, targetId = null)))

            verify(exactly = 1) { pushSender.send(any(), any()) }
        }
    }

    "기기가 없으면 보내지 않는다 — 웹 전용 회원" {
        val (notifier, pushSender, _, _) = fixture(deviceTokens = emptyList())

        notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))

        verify(exactly = 0) { pushSender.send(any(), any()) }
    }

    "payload" - {
        fun sentMessage(
            type: NotificationType,
            room: ChatRoom? = null,
            quizSet: QuizSet? = null,
            systemNotice: SystemNotice? = null,
            targetId: Long? = 100L,
        ): PushMessage {
            val (notifier, pushSender, _, _) = fixture(room = room, quizSet = quizSet, systemNotice = systemNotice)
            val messageSlot = slot<PushMessage>()
            every { pushSender.send(capture(messageSlot), any()) } returns Unit

            notifier.pushAll(listOf(notification(type, targetId = targetId)))

            return messageSlot.captured
        }

        "data 값은 전부 문자열이고, 뱃지는 미읽음 수다" {
            val message = sentMessage(NotificationType.CHAT_MESSAGE, room = ChatRoomFixture.group())

            message.data["notificationId"] shouldBe "8821"
            message.data["type"] shouldBe "CHAT_MESSAGE"
            message.unreadCount shouldBe 3
            message.tokens shouldBe listOf("token-1")
        }

        "deepLink — 채팅 계열은 방 종류로 경로가 갈린다" {
            sentMessage(NotificationType.CHAT_MESSAGE, room = ChatRoomFixture.group())
                .data["deepLink"] shouldBe "/chat/group/100/"
            sentMessage(NotificationType.CHAT_MESSAGE, room = ChatRoomFixture.personal())
                .data["deepLink"] shouldBe "/chat/one-on-one/100/"
            sentMessage(NotificationType.CHAT_ROOM_OPENED, room = ChatRoomFixture.group())
                .data["deepLink"] shouldBe "/chat/group/100/"
            sentMessage(NotificationType.CHAT_NO_MESSAGE, room = ChatRoomFixture.personal())
                .data["deepLink"] shouldBe "/chat/one-on-one/100/"
            // 재매칭 방도 1:1 화면이다 — FE 방 목록과 같은 이분법.
            sentMessage(NotificationType.CHAT_ENDING_SOON, room = ChatRoomFixture.rematch())
                .data["deepLink"] shouldBe "/chat/one-on-one/100/"
        }

        "deepLink — 평가 요청은 방 경로 밑의 rate 다" {
            sentMessage(NotificationType.REVIEW_REQUEST, room = ChatRoomFixture.personal())
                .data["deepLink"] shouldBe "/chat/one-on-one/100/rate/"
            sentMessage(NotificationType.REVIEW_REMINDER, room = ChatRoomFixture.group())
                .data["deepLink"] shouldBe "/chat/group/100/rate/"
        }

        "deepLink — 매칭 결과는 그 주의 매칭 유형으로 갈린다. /matching/ 은 1:1 결과 화면이라 그룹 주에는 후보가 없다" {
            val oneToOne = QuizSetFixture.create(matchingType = MatchingType.ONE_TO_ONE)
            val group = QuizSetFixture.create(matchingType = MatchingType.GROUP)

            sentMessage(NotificationType.MATCH_RESULT, quizSet = oneToOne).data["deepLink"] shouldBe "/matching/"
            sentMessage(NotificationType.NO_MATCH, quizSet = oneToOne).data["deepLink"] shouldBe "/matching/"
            sentMessage(NotificationType.MATCH_RESULT, quizSet = group).data["deepLink"] shouldBe "/matching/group/"
            sentMessage(NotificationType.NO_MATCH, quizSet = group).data["deepLink"] shouldBe "/matching/group/"
            sentMessage(NotificationType.MATCH_RESULT, quizSet = null).data["deepLink"] shouldBe null
        }

        "deepLink — 대화 신청은 수락하기 탭으로, 수락·거절은 1:1 매칭 화면으로 간다" {
            sentMessage(NotificationType.MATCH_REQUESTED).data["deepLink"] shouldBe "/matching/?tab=accept"
            sentMessage(NotificationType.MATCH_ACCEPTED).data["deepLink"] shouldBe "/matching/"
            sentMessage(NotificationType.MATCH_REJECTED).data["deepLink"] shouldBe "/matching/"
        }

        "deepLink — 유형이 종류를 내포하면 방을 조회하지 않는다" {
            sentMessage(NotificationType.GROUP_NOT_FORMED).data["deepLink"] shouldBe "/matching/group/"
            sentMessage(NotificationType.GROUP_FORMED).data["deepLink"] shouldBe "/chat/group/100/"
            sentMessage(NotificationType.VOTE_CREATED).data["deepLink"] shouldBe "/chat/group/100/"
            sentMessage(NotificationType.VOTE_CLOSED).data["deepLink"] shouldBe "/chat/group/100/"
            sentMessage(NotificationType.REMATCH_MATCHED).data["deepLink"] shouldBe "/chat/one-on-one/100/"
        }

        "deepLink — 제재 안내는 제재 화면으로, 신고 처리 안내는 이동 없이 보낸다" {
            sentMessage(NotificationType.SANCTION_IMPOSED).data["deepLink"] shouldBe "/sanction/"
            sentMessage(NotificationType.REPORT_ACTIONED).data.containsKey("deepLink") shouldBe false
        }

        "deepLink — 방이 지워졌으면 deepLink 없이 보낸다 (탭하면 앱만 열림)" {
            val message = sentMessage(NotificationType.CHAT_MESSAGE, room = null)

            message.data.containsKey("deepLink") shouldBe false
            message.data["notificationId"] shouldBe "8821"
        }

        "deepLink — 재매칭 신청·거절은 쌍이 나온 그룹 방의 평가 화면이다" {
            val pair = RematchFixture.create(sourceChatRoomId = 55L)
            val fixture = fixture(rematch = pair)
            val messageSlot = slot<PushMessage>()
            every { fixture.pushSender.send(capture(messageSlot), any()) } returns Unit

            fixture.notifier.pushAll(listOf(notification(NotificationType.REMATCH_REQUESTED, targetId = pair.id)))

            messageSlot.captured.data["deepLink"] shouldBe "/chat/group/55/rate/"
        }

        "deepLink — 퀴즈 오픈은 이번 주 퀴즈 화면이다" {
            sentMessage(NotificationType.QUIZ_OPENED).data["deepLink"] shouldBe "/quiz/current/"
            sentMessage(NotificationType.QUIZ_CLOSING_SOON).data["deepLink"] shouldBe "/quiz/current/"
        }

        "deepLink — 시스템 공지는 공지에 저장된 링크로 가고, 링크가 없으면 이동 없이 보낸다" {
            val linked = SystemNoticeFixture.create(deepLink = "https://absorbed-platypus-f50.notion.site/notice")
            sentMessage(NotificationType.SYSTEM_NOTICE, systemNotice = linked)
                .data["deepLink"] shouldBe "https://absorbed-platypus-f50.notion.site/notice"
            sentMessage(NotificationType.SYSTEM_NOTICE, systemNotice = SystemNoticeFixture.create())
                .data.containsKey("deepLink") shouldBe false
        }

        "ttl — 시효가 있는 알림에만 준다" {
            sentMessage(NotificationType.CHAT_MESSAGE, room = ChatRoomFixture.personal())
                .ttl shouldBe Duration.ofHours(1)
            sentMessage(NotificationType.CHAT_ENDING_SOON, room = ChatRoomFixture.personal())
                .ttl shouldBe Duration.ofHours(6)
            // 방이 열려 있는 72시간이 지나면 무의미하다.
            sentMessage(NotificationType.CHAT_ROOM_OPENED, room = ChatRoomFixture.personal())
                .ttl shouldBe Duration.ofDays(3)
            sentMessage(NotificationType.QUIZ_OPENED).ttl shouldBe Duration.ofDays(3)
            sentMessage(NotificationType.CHAT_NO_MESSAGE, room = ChatRoomFixture.personal())
                .ttl shouldBe Duration.ofDays(3)
            sentMessage(NotificationType.QUIZ_CLOSING_SOON).ttl shouldBe Duration.ofHours(6)
            sentMessage(NotificationType.MATCH_RESULT).ttl shouldBe null
        }
    }

    "같은 사건의 알림 여러 건이면 방 조회는 한 번이다 — 그룹 채팅 수신자 수만큼 반복하지 않는다" {
        val (notifier, pushSender, _, chatRoomRepository) = fixture(room = ChatRoomFixture.group())

        notifier.pushAll(
            listOf(
                notification(NotificationType.CHAT_MESSAGE, memberId = 1L),
                notification(NotificationType.CHAT_MESSAGE, memberId = 2L),
                notification(NotificationType.CHAT_MESSAGE, memberId = 3L),
            ),
        )

        verify(exactly = 1) { chatRoomRepository.findById(100L) }
        verify(exactly = 3) { pushSender.send(any(), any()) }
    }

    "발송 결과에 무효 토큰이 있으면 정리 빈으로 넘긴다" {
        val (notifier, pushSender, cleaner, _) = fixture(room = ChatRoomFixture.personal())
        val callbackSlot = slot<(PushSendResult) -> Unit>()
        every { pushSender.send(any(), capture(callbackSlot)) } returns Unit

        notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))
        callbackSlot.captured(PushSendResult(failureCodes = listOf("UNREGISTERED"), deadTokens = listOf("dead-token")))

        verify(exactly = 1) { cleaner.clean(listOf("dead-token")) }
    }

    "무효 토큰이 없으면 정리 빈을 부르지 않는다" {
        val (notifier, pushSender, cleaner, _) = fixture(room = ChatRoomFixture.personal())
        val callbackSlot = slot<(PushSendResult) -> Unit>()
        every { pushSender.send(any(), capture(callbackSlot)) } returns Unit

        notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))
        callbackSlot.captured(PushSendResult(failureCodes = listOf("UNAVAILABLE"), deadTokens = emptyList()))

        verify(exactly = 0) { cleaner.clean(any()) }
    }

    "발송 이력" - {
        "방 알림을 끈 회원은 건너뛴 이유를 남긴다" {
            val muted = ChatRoomMemberFixture.create(roomId = 100L, memberId = MEMBER_ID).apply { mute(MUTED_AT) }
            val fixture = fixture(room = ChatRoomFixture.personal(), roomMembers = listOf(muted))

            fixture.notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))

            fixture.savedHistories.map { it.skipReason } shouldBe listOf(PushSkipReason.MUTED)
        }

        "알림 토글을 끈 회원은 건너뛴 이유를 남긴다" {
            val chatOff = MemberNotificationSetting(memberId = MEMBER_ID, matching = true, chat = false, marketing = false)
            val fixture = fixture(setting = chatOff)

            fixture.notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))

            fixture.savedHistories.map { it.skipReason } shouldBe listOf(PushSkipReason.TOGGLE_OFF)
        }

        "기기가 없는 회원은 건너뛴 이유를 남긴다" {
            val fixture = fixture(deviceTokens = emptyList())

            fixture.notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))

            fixture.savedHistories.map { it.skipReason } shouldBe listOf(PushSkipReason.NO_DEVICE)
        }

        "건너뛴 이력은 한 번에 저장한다" {
            val fixture = fixture(deviceTokens = emptyList())

            fixture.notifier.pushAll(
                listOf(
                    notification(NotificationType.CHAT_MESSAGE),
                    notification(NotificationType.CHAT_MESSAGE, memberId = MEMBER_ID + 1, id = 8822L),
                ),
            )

            fixture.savedHistories.map { it.notificationId } shouldBe listOf(8821L, 8822L)
            verify(exactly = 1) { fixture.historyRepository.saveAll(any<List<PushSendHistory>>()) }
        }

        "보낸 알림은 마지막 FCM 응답이 왔을 때 한 번에 저장한다" {
            val fixture = fixture(room = ChatRoomFixture.personal())
            val callbacks = mutableListOf<(PushSendResult) -> Unit>()
            every { fixture.pushSender.send(any(), capture(callbacks)) } returns Unit
            val success = PushSendResult(failureCodes = emptyList(), deadTokens = emptyList())

            fixture.notifier.pushAll(
                listOf(
                    notification(NotificationType.CHAT_MESSAGE),
                    notification(NotificationType.CHAT_MESSAGE, memberId = MEMBER_ID + 1, id = 8822L),
                ),
            )
            callbacks[0](success)
            fixture.savedHistories shouldBe emptyList()
            callbacks[1](success)

            fixture.savedHistories.map { it.notificationId } shouldContainExactlyInAnyOrder listOf(8821L, 8822L)
        }

        "무효 토큰 정리가 실패해도 이력은 남긴다" {
            val fixture = fixture(room = ChatRoomFixture.personal())
            val callbackSlot = slot<(PushSendResult) -> Unit>()
            every { fixture.pushSender.send(any(), capture(callbackSlot)) } returns Unit
            every { fixture.cleaner.clean(any()) } throws RuntimeException("db down")

            fixture.notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))
            shouldNotThrowAny {
                callbackSlot.captured(
                    PushSendResult(failureCodes = listOf("UNREGISTERED"), deadTokens = listOf("dead")),
                )
            }

            fixture.savedHistories.single().failureCodes shouldBe "UNREGISTERED"
        }

        "FCM 응답이 오면 보낸 기기 수와 실패 코드를 남긴다" {
            val fixture = fixture(deviceTokens = listOf("token-1", "token-2"), room = ChatRoomFixture.personal())
            val callbackSlot = slot<(PushSendResult) -> Unit>()
            every { fixture.pushSender.send(any(), capture(callbackSlot)) } returns Unit

            fixture.notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))
            callbackSlot.captured(PushSendResult(failureCodes = listOf("UNAVAILABLE"), deadTokens = emptyList()))

            val history = fixture.savedHistories.single()
            history.skipReason shouldBe null
            history.deviceCount shouldBe 2
            history.failedDeviceCount shouldBe 1
            history.failureCodes shouldBe "UNAVAILABLE"
        }

        "한 명 조회가 실패해도 나머지 수신자에게는 보낸다" {
            val fixture = fixture(room = ChatRoomFixture.personal(), deviceLookupFailsFor = MEMBER_ID)
            val messages = mutableListOf<PushMessage>()
            every { fixture.pushSender.send(capture(messages), any()) } returns Unit

            fixture.notifier.pushAll(
                listOf(
                    notification(NotificationType.CHAT_MESSAGE),
                    notification(NotificationType.CHAT_MESSAGE, memberId = MEMBER_ID + 1, id = 8822L),
                ),
            )

            messages.map { it.data["notificationId"] } shouldBe listOf("8822")
        }

        "발송 호출이 실패한 알림은 모든 기기 실패로 남기고 다른 알림 이력도 저장한다" {
            val fixture = fixture(deviceTokens = listOf("token-1", "token-2"), room = ChatRoomFixture.personal())
            val callbacks = mutableListOf<(PushSendResult) -> Unit>()
            every { fixture.pushSender.send(match { it.data["notificationId"] == "8821" }, any()) } throws
                RuntimeException("firebase down")
            every { fixture.pushSender.send(match { it.data["notificationId"] == "8822" }, capture(callbacks)) } returns
                Unit

            fixture.notifier.pushAll(
                listOf(
                    notification(NotificationType.CHAT_MESSAGE),
                    notification(NotificationType.CHAT_MESSAGE, memberId = MEMBER_ID + 1, id = 8822L),
                ),
            )
            callbacks.single()(PushSendResult(failureCodes = emptyList(), deadTokens = emptyList()))

            val failed = fixture.savedHistories.single { it.notificationId == 8821L }
            failed.failedDeviceCount shouldBe 2
            failed.failureCodes shouldBe "SEND_ERROR"
            fixture.savedHistories.single { it.notificationId == 8822L }.failedDeviceCount shouldBe 0
        }

        "이력 저장이 실패해도 푸시는 나가고 예외가 밖으로 나가지 않는다" {
            val fixture = fixture(room = ChatRoomFixture.personal(), historySaveFails = true)
            val callbackSlot = slot<(PushSendResult) -> Unit>()
            every { fixture.pushSender.send(any(), capture(callbackSlot)) } returns Unit

            shouldNotThrowAny {
                fixture.notifier.pushAll(listOf(notification(NotificationType.CHAT_MESSAGE)))
                callbackSlot.captured(PushSendResult(failureCodes = emptyList(), deadTokens = emptyList()))
            }
            verify(exactly = 1) { fixture.pushSender.send(any(), any()) }
        }
    }

    "준비 조회가 실패해도 예외가 밖으로 나가지 않는다" {
        val settingRepository = mockk<MemberNotificationSettingRepository> {
            every { findByMemberId(MEMBER_ID) } throws RuntimeException("db down")
        }
        val notifier = PushNotifier(
            memberNotificationSettingRepository = settingRepository,
            memberDeviceRepository = mockk(),
            notificationRepository = mockk(),
            chatRoomMemberRepository = mockk(),
            notificationDeepLinks = mockk(),
            pushDeadDeviceCleaner = mockk(),
            pushSendHistoryRepository = mockk(),
            pushSender = mockk(),
        )

        shouldNotThrowAny {
            notifier.pushAll(listOf(notification(NotificationType.SYSTEM_NOTICE, targetId = null)))
        }
    }
})
