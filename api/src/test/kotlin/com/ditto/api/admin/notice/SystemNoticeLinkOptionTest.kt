package com.ditto.api.admin.notice

import com.ditto.api.notification.deeplink.NotificationDeepLinks
import com.ditto.common.exception.WarnException
import com.ditto.domain.notification.NotificationFixture
import com.ditto.domain.notification.entity.NotificationType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk

class SystemNoticeLinkOptionTest : FreeSpec({

    // 대상 행을 읽지 않는 유형만 쓰므로 저장소는 불리지 않는다.
    val notificationDeepLinks = NotificationDeepLinks(mockk(), mockk(), mockk(), mockk(), mockk())

    "앱 경로 항목은 같은 화면으로 가는 알림의 deepLink 와 같다" {
        mapOf(
            SystemNoticeLinkOption.CURRENT_QUIZ to NotificationType.QUIZ_OPENED,
            SystemNoticeLinkOption.ONE_TO_ONE_MATCHING to NotificationType.MATCH_ACCEPTED,
            SystemNoticeLinkOption.GROUP_MATCHING to NotificationType.GROUP_NOT_FORMED,
        ).forEach { (option, type) ->
            val notification = NotificationFixture.create(type = type, targetId = 1L)

            withClue(option) { option.fixedLink shouldBe notificationDeepLinks.deepLinkFor(notification) }
        }
    }

    "직접 입력은 어드민이 넣은 값을 쓰고, 비어 있으면 거부한다" {
        SystemNoticeLinkOption.CUSTOM.pickDeepLink("/records/") shouldBe "/records/"

        shouldThrow<WarnException> { SystemNoticeLinkOption.CUSTOM.pickDeepLink("  ") }
        shouldThrow<WarnException> { SystemNoticeLinkOption.CUSTOM.pickDeepLink(null) }
    }

    "정해진 항목은 직접 입력 값을 무시한다" {
        SystemNoticeLinkOption.CHAT_LIST.pickDeepLink("/ignored/") shouldBe "/chat/"
    }
})
