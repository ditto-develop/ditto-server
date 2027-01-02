package com.ditto.api.chat.dto

import com.ditto.domain.chat.entity.ChatMessage
import com.ditto.domain.chat.entity.ChatMessageType
import com.ditto.domain.chat.entity.ChatRoomMember
import java.time.LocalDateTime

data class ChatMessageResponse(
    val id: Long,
    val roomId: Long,
    // 서버가 만든 첫 대화 힌트(QUIZ_HINT)만 null.
    val senderId: Long?,
    val messageType: ChatMessageType,
    val content: String,
    // IMAGE 메시지의 열람용 presigned GET URL. TEXT 등에서는 null.
    val imageUrl: String?,
    val createdAt: LocalDateTime,
    // 안 읽은 참여자 수. 규칙은 ChatMessage.unreadCountAmong
    val unreadCount: Int,
    // 답장이면 인용한 원문. 방 목록의 lastMessage 에는 싣지 않는다.
    val parentMessage: ChatParentMessageResponse? = null,
    // 그룹 방 TEXT 에서 언급한 회원과 본문 위치. 없으면 빈 목록.
    val mentions: List<ChatMentionDto> = emptyList(),
) {
    companion object {
        fun of(
            message: ChatMessage,
            imageUrl: String?,
            roomMembers: Collection<ChatRoomMember>,
            parentMessage: ChatParentMessageResponse? = null,
        ): ChatMessageResponse =
            ChatMessageResponse(
                id = message.id,
                roomId = message.roomId,
                senderId = message.senderId,
                messageType = message.messageType,
                content = message.content,
                imageUrl = imageUrl,
                createdAt = message.createdAt,
                unreadCount = message.unreadCountAmong(roomMembers),
                parentMessage = parentMessage,
                mentions = message.mentions.map(ChatMentionDto::of),
            )

        /** SYSTEM 메시지는 unreadCount 가 항상 0 이라 참여자 목록이 필요 없다. */
        fun system(message: ChatMessage): ChatMessageResponse {
            require(message.messageType == ChatMessageType.SYSTEM) { "SYSTEM 메시지가 아닙니다: id=${message.id}" }
            return serverGenerated(message)
        }

        /** 서버가 만든 메시지(SYSTEM·QUIZ_HINT)는 unreadCount 가 항상 0 이라 참여자 목록이 필요 없다. */
        fun serverGenerated(message: ChatMessage): ChatMessageResponse {
            require(message.messageType.isServerGenerated) { "서버가 만든 메시지가 아닙니다: id=${message.id}" }
            return ChatMessageResponse(
                id = message.id,
                roomId = message.roomId,
                senderId = message.senderId,
                messageType = message.messageType,
                content = message.content,
                imageUrl = null,
                createdAt = message.createdAt,
                unreadCount = 0,
            )
        }
    }
}
