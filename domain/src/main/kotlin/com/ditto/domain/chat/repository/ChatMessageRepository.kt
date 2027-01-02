package com.ditto.domain.chat.repository

import com.ditto.domain.chat.entity.ChatMessage
import com.ditto.domain.chat.entity.ChatMessageType
import com.ditto.domain.chat.repository.querydsl.ChatMessageRepositoryCustom
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface ChatMessageRepository : JpaRepository<ChatMessage, Long>, ChatMessageRepositoryCustom {

    /** 방마다 마지막 메시지 시각. 방 목록을 방마다 조회하지 않고 한 번에 채운다. */
    @Query(
        "select m.roomId as roomId, max(m.createdAt) as lastMessageAt from ChatMessage m " +
            "where m.roomId in :roomIds group by m.roomId",
    )
    fun findLastMessageTimes(@Param("roomIds") roomIds: Collection<Long>): List<RoomLastMessageTime>

    fun findByRoomIdIn(roomIds: Collection<Long>): List<ChatMessage>

    /**
     * 방마다 사건 기록([ChatMessageType.SYSTEM])을 남긴 회원을 오래된 순으로 준다.
     * 엔티티로 읽으면 본문까지 복호화해서, 풀 수 없는 행 하나가 함께 조회한 방 전부를 실패시킨다. 그래서 보낸 사람만 읽는다.
     */
    @Query(
        "select m.roomId as roomId, m.senderId as senderId from ChatMessage m " +
            "where m.roomId in :roomIds and m.messageType = com.ditto.domain.chat.entity.ChatMessageType.SYSTEM " +
            "and m.senderId is not null order by m.id",
    )
    fun findSystemMessageSenders(@Param("roomIds") roomIds: Collection<Long>): List<RoomSystemMessageSender>

    /** 방의 가장 최근 메시지 (목록 미리보기용) */
    fun findFirstByRoomIdOrderByIdDesc(roomId: Long): ChatMessage?

    fun countByRoomId(roomId: Long): Long

    /** 읽음 커서로 보낸 id 가 이 방의 메시지인지. 다른 방 id 나 없는 id 로 커서가 전진하면 되돌릴 수 없다. */
    fun existsByIdAndRoomId(id: Long, roomId: Long): Boolean

    fun existsByRoomIdAndIdLessThan(roomId: Long, id: Long): Boolean
}
