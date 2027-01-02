package com.ditto.api.chat.dto

data class ChatMessagesResponse(
    val messages: List<ChatMessageResponse>,
    val nextCursor: Long?,
    // 조회한 시점의 내 읽음 위치. 아직 읽은 적이 없으면 null.
    val myLastReadMessageId: Long?,
)
