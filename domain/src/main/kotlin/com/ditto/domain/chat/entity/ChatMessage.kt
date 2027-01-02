package com.ditto.domain.chat.entity

import com.ditto.domain.BaseEntity
import com.ditto.domain.chat.converter.ChatContentConverter
import com.ditto.domain.chat.converter.ChatMentionsConverter
import jakarta.persistence.Column
import jakarta.persistence.Convert
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import org.hibernate.annotations.Comment

@Entity
@Table(
    name = "chat_message",
    indexes = [
        // 방별 메시지 커서 페이징 (room_id + id 역순 조회)
        Index(name = "chat_message_index_1", columnList = "room_id, id"),
    ],
)
class ChatMessage private constructor(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Comment("채팅방 ID")
    @Column(name = "room_id", nullable = false)
    val roomId: Long,

    /** 보낸 회원. 서버가 만든 첫 대화 힌트([ChatMessageType.QUIZ_HINT])만 null 이다. */
    @Comment("보낸 회원 ID (서버가 만든 첫 대화 힌트는 NULL)")
    @Column(name = "sender_id", nullable = true)
    val senderId: Long?,

    @Comment("메시지 유형 (TEXT, IMAGE, SYSTEM, QUIZ_HINT, QUIZ_CARD)")
    @Enumerated(EnumType.STRING)
    @Column(name = "message_type", nullable = false, length = 20)
    val messageType: ChatMessageType,

    @Comment("답장 대상 메시지 ID (답장이 아니면 NULL)")
    @Column(name = "parent_message_id", nullable = true)
    val parentMessageId: Long? = null,

    @Comment("메시지 내용 (암호화 저장)")
    @Convert(converter = ChatContentConverter::class)
    @Column(nullable = false, length = STORED_CONTENT_LENGTH)
    val content: String,

    @Comment("언급한 회원과 본문 위치 (회원ID:시작:끝, 없으면 NULL)")
    @Convert(converter = ChatMentionsConverter::class)
    @Column(nullable = true, length = STORED_MENTIONS_LENGTH)
    val mentions: List<ChatMention> = emptyList(),
) : BaseEntity() {

    /**
     * 이 메시지를 아직 안 읽은 참여자 수. 발신자와 이탈자는 세지 않는다.
     * 발신자 커서는 본인 메시지를 안 가리킬 수 있어 넣으면 1이 남고, 이탈자는 영영 안 읽어 숫자가 줄지 않는다.
     * 서버가 만든 메시지(SYSTEM·QUIZ_HINT)는 0. 조회자와 무관한 값이라 REST 와 STOMP 가 같은 수를 낸다.
     */
    fun unreadCountAmong(roomMembers: Collection<ChatRoomMember>): Int {
        if (messageType.isServerGenerated) {
            return 0
        }
        return roomMembers.count { it.memberId != senderId && !it.hasLeft && !it.hasRead(id) }
    }

    /** SYSTEM·QUIZ_HINT 는 회원이 한 말이 아니라 답장할 수 없다. */
    fun canBeRepliedToIn(roomId: Long): Boolean = this.roomId == roomId && !messageType.isServerGenerated

    companion object {
        /** 텍스트 메시지 상한. */
        const val MAX_CONTENT_LENGTH = 1000

        /**
         * 암호화하면 길어진다. 텍스트는 상한까지 한글로 채워도 4,047자지만, 질문 카드·힌트는 문항·선택지·힌트 질문을
         * JSON 으로 함께 실어(한글 최대 약 1,300자) 암호문이 6,000자를 넘을 수 있어 여유를 둔다.
         */
        const val STORED_CONTENT_LENGTH = 8200

        /** 언급 하나가 길어야 30자(회원 ID 19자 + 위치 4자씩 + 구분자)라 [ChatMention.MAX_PER_MESSAGE]개가 들어간다. */
        const val STORED_MENTIONS_LENGTH = 1000

        fun of(
            roomId: Long,
            senderId: Long,
            content: String,
            messageType: ChatMessageType = ChatMessageType.TEXT,
            parentMessageId: Long? = null,
            mentions: List<ChatMention> = emptyList(),
        ): ChatMessage = ChatMessage(
            roomId = roomId,
            senderId = senderId,
            messageType = messageType,
            parentMessageId = parentMessageId,
            content = content,
            mentions = mentions,
        )

        /**
         * 방에서 일어난 사건을 대화 흐름에 남긴다.
         *
         * [content]에는 완성된 문장이 아니라 사건 코드(`USER_LEFT` 등)를 넣는다 —
         * 같은 사건이라도 조회자에 따라 문구가 달라지기 때문이다(1:1에서 나간 본인에게
         * "상대방이 채팅을 종료했습니다"는 거짓이고, 그룹은 닉네임을 붙여야 한다).
         * 표시 문구는 [senderId]와 방 유형을 아는 클라이언트가 만든다.
         * 코드 목록은 `docs/domains/chat.md` 참조.
         */
        fun system(roomId: Long, senderId: Long, content: String): ChatMessage =
            of(
                roomId = roomId,
                senderId = senderId,
                content = content,
                messageType = ChatMessageType.SYSTEM,
            )

        /**
         * 방이 열리는 순간 서버가 남기는 첫 대화 힌트. 보낸 사람이 없다.
         * [content]는 문장이 아니라 구조화 JSON 이다 — 문구는 보는 사람과 방 유형을 아는 FE 가 만든다.
         */
        fun quizHint(roomId: Long, content: String): ChatMessage =
            ChatMessage(
                roomId = roomId,
                senderId = null,
                messageType = ChatMessageType.QUIZ_HINT,
                content = content,
            )
    }
}
