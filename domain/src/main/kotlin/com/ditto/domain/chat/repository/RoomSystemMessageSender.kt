package com.ditto.domain.chat.repository

/** [ChatMessageRepository.findSystemMessageSenders]의 한 줄. */
interface RoomSystemMessageSender {
    val roomId: Long
    val senderId: Long
}
