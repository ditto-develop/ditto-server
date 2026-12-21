package com.ditto.domain.notification.entity

import com.ditto.common.exception.WarnException
import com.ditto.domain.notification.SystemNoticeFixture
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class SystemNoticeTest : FreeSpec({

    "만들 때는 발송 중(수신 수 없음)이고, 발송이 끝나면 적재된 수를 남긴다" {
        val notice = SystemNoticeFixture.create(targetCount = 150)
        notice.isSending shouldBe true
        notice.recipientCount shouldBe null
        notice.targetCount shouldBe 150

        notice.recordRecipientCount(120)

        notice.isSending shouldBe false
        notice.recipientCount shouldBe 120
    }

    "문구 검증" - {
        "앞뒤 공백을 지우고, 비어진 본문은 null 로 둔다" {
            val notice = SystemNoticeFixture.create(title = "  공지  ", body = "   ")

            notice.title shouldBe "공지"
            notice.body shouldBe null
        }

        // 브라우저 폼은 textarea 줄바꿈을 CRLF 로 보낸다. 화면 maxlength 를 통과한 500자가 거부되면 안 된다.
        "줄바꿈은 LF 로 맞춘 뒤 길이를 센다" {
            val body = ("가".repeat(98) + "\r\n").repeat(5)

            val notice = SystemNoticeFixture.create(body = body)

            notice.body shouldBe ("가".repeat(98) + "\n").repeat(4) + "가".repeat(98)
        }

        "제목이 비어 있으면 거부한다" {
            shouldThrow<WarnException> { SystemNoticeFixture.create(title = "   ") }
        }

        "제목이 100자를 넘으면 거부한다" {
            shouldThrow<WarnException> { SystemNoticeFixture.create(title = "가".repeat(101)) }
            SystemNoticeFixture.create(title = "가".repeat(100)).title.length shouldBe 100
        }

        "본문이 500자를 넘으면 거부한다" {
            shouldThrow<WarnException> { SystemNoticeFixture.create(body = "가".repeat(501)) }
        }
    }

    "링크" - {
        "비어 있으면 링크 없는 공지다" {
            SystemNoticeFixture.create(deepLink = "   ").deepLink shouldBe null
            SystemNoticeFixture.create(deepLink = null).deepLink shouldBe null
        }

        "앱 경로는 끝 슬래시를 붙이고, 쿼리와 해시는 슬래시 뒤에 둔다" {
            SystemNoticeFixture.create(deepLink = " /quiz/current ").deepLink shouldBe "/quiz/current/"
            SystemNoticeFixture.create(deepLink = "/matching?tab=accept").deepLink shouldBe "/matching/?tab=accept"
            SystemNoticeFixture.create(deepLink = "/records#top").deepLink shouldBe "/records/#top"
            SystemNoticeFixture.create(deepLink = "/matching/group/").deepLink shouldBe "/matching/group/"
            SystemNoticeFixture.create(deepLink = "/").deepLink shouldBe "/"
        }

        "https 주소는 그대로 둔다" {
            val notion = "https://absorbed-platypus-f50.notion.site/3fc6d9645e8b8089b7a2dc0ba9121ae8?source=copy_link"

            SystemNoticeFixture.create(deepLink = notion).deepLink shouldBe notion
            SystemNoticeFixture.create(deepLink = "https://ditto.pics/quiz/current/").deepLink shouldBe "https://ditto.pics/quiz/current/"
        }

        "앱 웹뷰 안에서 열리는 도메인은 거부한다" {
            listOf(
                "https://pf.kakao.com/_abc",
                "https://kakao.com/",
                "https://appleid.apple.com/",
                "https://api.ditto.pics/",
                "https://ALPHA.ditto.pics/",
                "https://pf.kakao.com./_abc",
                "https://ditto.pics./quiz/current/",
                "https://ditto.pics@evil.example/",
                "https://ditto.pics.evil.example/",
                "https://ditto.picsart.com/",
            ).forEach { link ->
                shouldThrow<WarnException> { SystemNoticeFixture.create(deepLink = link) }
            }
        }

        "앱 경로도 https 주소도 아니면 거부한다" {
            listOf(
                "http://ditto.pics/",
                "javascript:alert(1)",
                "intent://scan/#Intent;scheme=zxing;end",
                "https:///no-host",
                "https://exa mple.com/",
                "//evil.example/",
                "/\\evil.example/",
                "/quiz current/",
                "quiz/current/",
            ).forEach { link ->
                shouldThrow<WarnException> { SystemNoticeFixture.create(deepLink = link) }
            }
        }

        "//로 시작하면 다른 사이트 주소로 읽히니 따로 안내한다" {
            val error = shouldThrow<WarnException> { SystemNoticeFixture.create(deepLink = "//evil.example/") }

            error.message shouldContain "//"
        }

        "끝 슬래시까지 붙인 길이가 500자를 넘으면 거부한다" {
            val fullPath = "/" + "a".repeat(498) + "/"
            SystemNoticeFixture.create(deepLink = fullPath).deepLink shouldBe fullPath

            shouldThrow<WarnException> { SystemNoticeFixture.create(deepLink = "/" + "a".repeat(499)) }
        }
    }
})
