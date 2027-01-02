package com.ditto.api.chat

import com.ditto.api.chat.dto.ChatMentionDto
import com.ditto.api.chat.service.ChatService
import com.ditto.api.support.IntegrationTest
import com.ditto.domain.chat.ChatRoomFixture
import com.ditto.domain.chat.ChatRoomMemberFixture
import com.ditto.domain.chat.entity.ChatMention
import com.ditto.domain.chat.entity.ChatRoom
import com.ditto.domain.chat.repository.ChatRoomMemberRepository
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.Member
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime
import javax.sql.DataSource

class ChatMentionTest(
    private val chatService: ChatService,
    private val chatRoomRepository: ChatRoomRepository,
    private val chatRoomMemberRepository: ChatRoomMemberRepository,
    private val memberRepository: MemberRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    fun saveMember(nickname: String): Member =
        memberRepository.save(MemberFixture.create(nickname = nickname, status = MemberStatus.ACTIVE))

    fun join(room: ChatRoom, vararg members: Member) = members.forEach {
        chatRoomMemberRepository.save(ChatRoomMemberFixture.create(roomId = room.id, memberId = it.id))
    }

    fun saveGroupRoom(vararg members: Member): ChatRoom =
        chatRoomRepository.save(ChatRoomFixture.group()).also { join(it, *members) }

    /** [content]에서 [text]가 나오는 [occurrence]번째 자리를 언급으로 만든다. */
    fun mentionOf(member: Member, content: String, text: String = "@${member.nickname}", occurrence: Int = 1): ChatMention {
        var start = -1
        repeat(occurrence) { start = content.indexOf(text, start + 1) }
        return ChatMention(member.id, start, start + text.length)
    }

    fun storedMentions(room: ChatRoom, reader: Member): List<ChatMentionDto> =
        chatService.getMessages(reader.id, room.id, cursor = null, size = 30).messages.single().mentions

    "그룹 방에서 언급하면 저장되고 전송 응답과 메시지 조회에 같은 값이 실린다" {
        val sender = saveMember("보낸이")
        val sumin = saveMember("수민")
        val room = saveGroupRoom(sender, sumin)
        val content = "@수민 안녕"

        val sent = chatService.sendMessage(sender.id, room.id, content, mentions = listOf(mentionOf(sumin, content)))

        sent.mentions shouldBe listOf(ChatMentionDto(sumin.id, 0, 3))
        storedMentions(room, sumin) shouldBe sent.mentions
    }

    "같은 사람을 두 번 부르고 여러 명을 불러도 이모지 앞뒤 위치가 맞는다" {
        val sender = saveMember("보낸이")
        val sumin = saveMember("수민")
        val jiho = saveMember("지호")
        val room = saveGroupRoom(sender, sumin, jiho)
        val content = "😀@수민 @지호👋 그리고 @수민!"

        val sent = chatService.sendMessage(
            sender.id, room.id, content,
            mentions = listOf(mentionOf(jiho, content), mentionOf(sumin, content, occurrence = 2), mentionOf(sumin, content)),
        )

        sent.mentions.map { it.memberId } shouldBe listOf(sumin.id, jiho.id, sumin.id)
        sent.mentions.map { content.substring(it.start, it.end) } shouldBe listOf("@수민", "@지호", "@수민")
        sent.mentions.first().start shouldBe 2 // 이모지는 UTF-16 으로 두 자리다
    }

    "앞 공백을 떼고 저장하면 위치도 저장한 본문에 맞춘다" {
        val sender = saveMember("보낸이")
        val sumin = saveMember("수민")
        val room = saveGroupRoom(sender, sumin)
        val content = "  \n@수민 안녕  "

        val sent = chatService.sendMessage(sender.id, room.id, content, mentions = listOf(mentionOf(sumin, content)))

        sent.content shouldBe "@수민 안녕"
        sent.mentions shouldBe listOf(ChatMentionDto(sumin.id, 0, 3))
    }

    "답장에도 언급을 붙일 수 있다" {
        val sender = saveMember("보낸이")
        val sumin = saveMember("수민")
        val room = saveGroupRoom(sender, sumin)
        val parent = chatService.sendMessage(sumin.id, room.id, "주말에 뭐 해요?")

        val sent = chatService.sendMessage(
            sender.id, room.id, "@수민 등산이요",
            parentMessageId = parent.id, mentions = listOf(ChatMention(sumin.id, 0, 3)),
        )

        sent.parentMessage?.id shouldBe parent.id
        sent.mentions.single().memberId shouldBe sumin.id
    }

    "본문에 @닉네임만 있으면 언급이 아니다" {
        val sender = saveMember("보낸이")
        val sumin = saveMember("수민")
        val room = saveGroupRoom(sender, sumin)

        chatService.sendMessage(sender.id, room.id, "@수민 안녕").mentions shouldBe emptyList()
        storedMentions(room, sumin) shouldBe emptyList()
    }

    "쓸 수 없는 언급은 빼고 메시지는 보낸다" - {
        "나, 나간 사람, 다른 방 회원은 언급할 수 없다" {
            val sender = saveMember("보낸이")
            val sumin = saveMember("수민")
            val leaver = saveMember("나간이")
            val outsider = saveMember("바깥")
            val room = saveGroupRoom(sender, sumin)
            chatRoomMemberRepository.save(
                ChatRoomMemberFixture.create(roomId = room.id, memberId = leaver.id)
                    .apply { leave(LocalDateTime.of(2026, 3, 13, 12, 0)) },
            )
            val content = "@보낸이 @수민 @나간이 @바깥"

            val sent = chatService.sendMessage(
                sender.id, room.id, content,
                mentions = listOf(sender, sumin, leaver, outsider).map { mentionOf(it, content) },
            )

            sent.content shouldBe content
            sent.mentions.map { it.memberId } shouldBe listOf(sumin.id)
        }

        "위치가 본문을 벗어나거나 닉네임과 다르면 뺀다" {
            val sender = saveMember("보낸이")
            val sumin = saveMember("수민")
            val room = saveGroupRoom(sender, sumin)

            val sent = chatService.sendMessage(
                sender.id, room.id, "@수민 안녕",
                mentions = listOf(
                    ChatMention(sumin.id, -1, 2),
                    ChatMention(sumin.id, 0, 99),
                    ChatMention(sumin.id, 3, 3),
                    ChatMention(sumin.id, 3, 0),
                    ChatMention(sumin.id, 1, 4),
                    ChatMention(sumin.id, Int.MIN_VALUE, Int.MAX_VALUE),
                ),
            )

            sent.content shouldBe "@수민 안녕"
            sent.mentions shouldBe emptyList()
        }

        "같은 자리를 두 번 보내면 하나만 남기고 상한을 넘으면 앞에서부터 남긴다" {
            val sender = saveMember("보낸이")
            val sumin = saveMember("수민")
            val room = saveGroupRoom(sender, sumin)
            val content = "@수민 ".repeat(25)
            val mentions = (1..25).map { mentionOf(sumin, content, occurrence = it) }

            val sent = chatService.sendMessage(sender.id, room.id, content, mentions = mentions + mentions.first())

            sent.mentions.size shouldBe ChatMention.MAX_PER_MESSAGE
            sent.mentions.map { it.start }.distinct().size shouldBe ChatMention.MAX_PER_MESSAGE
            sent.mentions.first().start shouldBe 0
        }
    }

    "두 사람 방에서는 언급을 저장하지 않는다" {
        val sender = saveMember("보낸이")
        val sumin = saveMember("수민")
        val room = chatRoomRepository.save(ChatRoomFixture.personal()).also { join(it, sender, sumin) }

        chatService.sendMessage(sender.id, room.id, "@수민 안녕", mentions = listOf(ChatMention(sumin.id, 0, 3)))
            .mentions shouldBe emptyList()
    }

    "메시지 조회가 조회 시점의 내 읽음 위치를 준다" {
        val me = saveMember("나")
        val other = saveMember("상대")
        val room = saveGroupRoom(me, other)
        val first = chatService.sendMessage(other.id, room.id, "첫 번째")
        val second = chatService.sendMessage(other.id, room.id, "두 번째")
        fun myLastRead(member: Member, cursor: Long? = null) =
            chatService.getMessages(member.id, room.id, cursor = cursor, size = 30).myLastReadMessageId

        myLastRead(me) shouldBe null

        chatService.markAsRead(me.id, room.id, first.id)
        myLastRead(me) shouldBe first.id
        myLastRead(me, cursor = second.id) shouldBe first.id // 과거 페이지에도 같은 값이 온다
        myLastRead(other) shouldBe null // 남의 읽음은 영향을 주지 않는다

        chatService.markAsRead(me.id, room.id, second.id)
        myLastRead(me) shouldBe second.id
    }
})
