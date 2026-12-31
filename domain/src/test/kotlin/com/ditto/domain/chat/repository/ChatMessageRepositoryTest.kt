package com.ditto.domain.chat.repository

import com.ditto.domain.chat.ChatMessageFixture
import com.ditto.domain.chat.entity.ChatMessage
import com.ditto.domain.support.IntegrationTest
import io.kotest.matchers.shouldBe
import javax.sql.DataSource

class ChatMessageRepositoryTest(
    private val chatMessageRepository: ChatMessageRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    "findByRoomIdWithCursor — 방 메시지 커서 페이징(최신순)" - {
        "given: 방에 메시지 5개가 있을 때" - {
            "when: cursor 없이 size=2 로 조회하면" - {
                "then: 최신순으로 2개를 반환한다" {
                    (1..5).forEach {
                        chatMessageRepository.save(ChatMessage.of(roomId = 1L, senderId = 1L, content = "m$it"))
                    }

                    val result = chatMessageRepository.findByRoomIdWithCursor(roomId = 1L, cursor = null, size = 2)

                    result.map { it.content } shouldBe listOf("m5", "m4")
                }
            }

            "when: cursor 를 주면" - {
                "then: 그 id 미만(더 과거)만 최신순으로 반환한다" {
                    val saved = (1..5).map {
                        chatMessageRepository.save(ChatMessage.of(roomId = 1L, senderId = 1L, content = "m$it"))
                    }

                    val result = chatMessageRepository.findByRoomIdWithCursor(roomId = 1L, cursor = saved[2].id, size = 10)

                    result.map { it.id } shouldBe listOf(saved[1].id, saved[0].id)
                }
            }
        }

        "given: fromMessageId 를 주면" - {
            "then: 그 id 이상 cursor 미만만 최신순으로 반환한다" {
                val saved = (1..5).map {
                    chatMessageRepository.save(ChatMessage.of(roomId = 1L, senderId = 1L, content = "m$it"))
                }

                val result = chatMessageRepository.findByRoomIdWithCursor(
                    roomId = 1L, cursor = saved[4].id, size = 10, fromMessageId = saved[1].id,
                )

                result.map { it.id } shouldBe listOf(saved[3].id, saved[2].id, saved[1].id)
            }
        }

        "given: 서로 다른 방의 메시지가 섞여 있을 때" - {
            "when: 특정 방으로 조회하면" - {
                "then: 그 방 메시지만 반환한다" {
                    chatMessageRepository.save(ChatMessage.of(roomId = 1L, senderId = 1L, content = "a"))
                    chatMessageRepository.save(ChatMessage.of(roomId = 2L, senderId = 1L, content = "b"))

                    val result = chatMessageRepository.findByRoomIdWithCursor(roomId = 1L, cursor = null, size = 10)

                    result.map { it.content } shouldBe listOf("a")
                }
            }
        }
    }

    "countUnread — 회원이 안 읽은 메시지 수" - {
        "읽은 적이 없으면 방의 처음부터, 있으면 커서 뒤부터 센다" {
            val saved = (1..3).map { chatMessageRepository.save(ChatMessageFixture.create(roomId = 1L, senderId = 2L)) }

            chatMessageRepository.countUnread(roomId = 1L, memberId = 1L, lastReadMessageId = null) shouldBe 3L
            chatMessageRepository.countUnread(roomId = 1L, memberId = 1L, lastReadMessageId = saved[0].id) shouldBe 2L
        }

        "내가 보낸 메시지와 첫 대화 힌트, 다른 방 메시지는 세지 않는다" {
            chatMessageRepository.save(ChatMessage.quizHint(roomId = 1L, content = "{}"))
            chatMessageRepository.save(ChatMessageFixture.create(roomId = 1L, senderId = 1L))
            chatMessageRepository.save(ChatMessageFixture.create(roomId = 1L, senderId = 2L))
            chatMessageRepository.save(ChatMessageFixture.create(roomId = 2L, senderId = 2L))

            chatMessageRepository.countUnread(roomId = 1L, memberId = 1L, lastReadMessageId = null) shouldBe 1L
        }

        "SYSTEM 메시지는 남이 일으킨 것만 센다" {
            chatMessageRepository.save(ChatMessage.system(roomId = 1L, senderId = 1L, content = "VOTE_CREATED:1"))
            chatMessageRepository.save(ChatMessage.system(roomId = 1L, senderId = 2L, content = "USER_LEFT"))

            chatMessageRepository.countUnread(roomId = 1L, memberId = 1L, lastReadMessageId = null) shouldBe 1L
        }
    }
})
