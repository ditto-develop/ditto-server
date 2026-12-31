package com.ditto.domain.chat.repository.querydsl

import com.ditto.domain.chat.entity.ChatMessage

interface ChatMessageRepositoryCustom {

    /**
     * 방의 메시지를 최신순(id DESC)으로 size 개 조회한다.
     * cursor 가 주어지면 그 id 미만(더 과거)만 조회 — 위로 스크롤 페이징용.
     * fromMessageId 가 주어지면 그 id 이상만 조회한다(답장 원문까지 한 번에 불러오기).
     */
    fun findByRoomIdWithCursor(roomId: Long, cursor: Long?, size: Int, fromMessageId: Long? = null): List<ChatMessage>

    /**
     * 회원이 방에서 안 읽은 메시지 수. lastReadMessageId 가 null 이면 처음부터 센다.
     * 본인이 보낸 메시지와 첫 대화 힌트는 세지 않는다.
     */
    fun countUnread(roomId: Long, memberId: Long, lastReadMessageId: Long?): Long
}
