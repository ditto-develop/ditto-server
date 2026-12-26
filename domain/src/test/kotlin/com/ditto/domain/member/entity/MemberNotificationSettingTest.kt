package com.ditto.domain.member.entity

import com.ditto.domain.notification.entity.NotificationCategory
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

class MemberNotificationSettingTest : FreeSpec(
    {
        "defaultOf" - {
            "매칭·채팅·답글은 수신, 마케팅은 미수신이 기본이다" {
                val setting = MemberNotificationSetting.defaultOf(memberId = 1L)

                setting.memberId shouldBe 1L
                setting.matching shouldBe true
                setting.chat shouldBe true
                setting.marketing shouldBe false
                setting.commentReply shouldBe true
            }
        }

        "allowsPush" - {
            "답글 알림은 답글 스위치를 따른다" {
                val setting = MemberNotificationSetting.defaultOf(memberId = 1L)
                setting.update(NotificationSettingChanges(commentReply = false))

                setting.allowsPush(NotificationCategory.COMMENT) shouldBe false
                setting.allowsPush(NotificationCategory.CHAT) shouldBe true
            }
        }

        "update" - {
            "값이 온 항목만 바꾼다" {
                val setting = MemberNotificationSetting.defaultOf(memberId = 1L)

                setting.update(NotificationSettingChanges(chat = false))

                setting.matching shouldBe true
                setting.chat shouldBe false
                setting.marketing shouldBe false
            }

            "네 항목을 한 번에 바꿀 수 있다" {
                val setting = MemberNotificationSetting.defaultOf(memberId = 1L)

                setting.update(NotificationSettingChanges(matching = false, chat = false, marketing = true, commentReply = false))

                setting.matching shouldBe false
                setting.chat shouldBe false
                setting.marketing shouldBe true
                setting.commentReply shouldBe false
            }

            "모두 null이면 아무것도 바뀌지 않는다" {
                val setting = MemberNotificationSetting.defaultOf(memberId = 1L)

                setting.update(NotificationSettingChanges())

                setting.matching shouldBe true
                setting.chat shouldBe true
                setting.marketing shouldBe false
            }
        }
    },
)
