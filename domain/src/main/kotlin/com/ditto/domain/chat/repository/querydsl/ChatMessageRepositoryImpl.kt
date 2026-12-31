package com.ditto.domain.chat.repository.querydsl

import com.ditto.domain.chat.entity.ChatMessage
import com.ditto.domain.chat.entity.ChatMessageType
import com.ditto.domain.chat.entity.QChatMessage.chatMessage
import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.transaction.annotation.Transactional

@Transactional(readOnly = true)
class ChatMessageRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : ChatMessageRepositoryCustom {

    override fun findByRoomIdWithCursor(
        roomId: Long,
        cursor: Long?,
        size: Int,
        fromMessageId: Long?,
    ): List<ChatMessage> =
        queryFactory
            .selectFrom(chatMessage)
            .where(
                chatMessage.roomId.eq(roomId),
                cursor?.let { chatMessage.id.lt(it) },
                fromMessageId?.let { chatMessage.id.goe(it) },
            )
            .orderBy(chatMessage.id.desc())
            .limit(size.toLong())
            .fetch()

    override fun countUnread(roomId: Long, memberId: Long, lastReadMessageId: Long?): Long =
        queryFactory
            .select(chatMessage.count())
            .from(chatMessage)
            .where(
                chatMessage.roomId.eq(roomId),
                lastReadMessageId?.let { chatMessage.id.gt(it) },
                chatMessage.senderId.ne(memberId),
                chatMessage.messageType.ne(ChatMessageType.QUIZ_HINT),
            )
            .fetchOne() ?: 0L
}
