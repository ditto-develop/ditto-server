package com.ditto.domain.chat.converter

import com.ditto.domain.chat.entity.ChatMention
import com.ditto.domain.chat.entity.ChatMessage
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe

class ChatMentionsConverterTest : FreeSpec({

    val converter = ChatMentionsConverter()

    "언급을 회원ID:시작:끝 으로 이어 저장하고 그대로 읽는다" {
        val mentions = listOf(ChatMention(7L, 0, 3), ChatMention(8L, 5, 9))

        val stored = converter.convertToDatabaseColumn(mentions)

        stored shouldBe "7:0:3,8:5:9"
        converter.convertToEntityAttribute(stored) shouldBe mentions
    }

    "언급이 없으면 NULL 로 저장하고 NULL 은 빈 목록으로 읽는다" {
        converter.convertToDatabaseColumn(emptyList()) shouldBe null
        converter.convertToDatabaseColumn(null) shouldBe null
        converter.convertToEntityAttribute(null) shouldBe emptyList()
    }

    "가장 긴 값으로 상한까지 채워도 컬럼에 들어간다" {
        val longest = List(ChatMention.MAX_PER_MESSAGE) {
            ChatMention(Long.MAX_VALUE, ChatMessage.MAX_CONTENT_LENGTH, ChatMessage.MAX_CONTENT_LENGTH)
        }

        converter.convertToDatabaseColumn(longest)!!.length shouldBeLessThanOrEqual ChatMessage.STORED_MENTIONS_LENGTH
    }
})
