package com.ditto.api.chat.dto

import com.ditto.domain.chat.entity.ChatMention

/** 전송과 조회가 같은 모양을 쓴다. 위치는 UTF-16 단위이고 [start]는 `@`부터, [end]는 포함하지 않는다. */
data class ChatMentionDto(
    val memberId: Long,
    val start: Int,
    val end: Int,
) {
    fun toMention(): ChatMention = ChatMention(memberId = memberId, start = start, end = end)

    companion object {
        fun of(mention: ChatMention): ChatMentionDto =
            ChatMentionDto(memberId = mention.memberId, start = mention.start, end = mention.end)
    }
}
