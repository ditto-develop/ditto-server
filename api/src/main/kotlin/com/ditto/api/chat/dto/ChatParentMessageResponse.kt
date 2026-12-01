package com.ditto.api.chat.dto

import com.ditto.domain.chat.entity.ChatMessage
import com.ditto.domain.chat.entity.ChatMessageType

/** 답장 말풍선 위에 인용하는 원문. 원문을 누르면 messageId 로 그 위치까지 불러온다. */
data class ChatParentMessageResponse(
    val messageId: Long,
    val senderId: Long?,
    val messageType: ChatMessageType,
    // QUIZ_CARD 는 카드 JSON 그대로다.
    val content: String,
    // IMAGE 원문의 열람용 presigned GET URL. 그 밖에는 null.
    val imageUrl: String?,
) {
    companion object {
        fun of(parent: ChatMessage, imageUrl: String?): ChatParentMessageResponse =
            ChatParentMessageResponse(
                messageId = parent.id,
                senderId = parent.senderId,
                messageType = parent.messageType,
                content = parent.content,
                imageUrl = imageUrl,
            )
    }
}
