package com.ditto.api.chat.service

import com.ditto.domain.chat.entity.ChatMention
import com.ditto.domain.chat.entity.ChatRoomMember
import com.ditto.domain.member.repository.MemberRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.stereotype.Component

/**
 * 앱이 보낸 언급 중 쓸 수 있는 것만 남긴다.
 *
 * 쓸 수 없는 언급이 있어도 메시지는 보낸다. STOMP 전송 거부는 앱에 닿지 않아서, 거부하면 상대가 막 나간 순간에
 * 보낸 메시지가 말없이 사라진다.
 */
@Component
class ChatMentionResolver(
    private val memberRepository: MemberRepository,
) {
    /**
     * [sentContent]는 앱이 보낸 그대로의 본문이고 [mentions]의 위치도 그 기준이다.
     * 저장하는 본문은 앞뒤 공백을 떼므로 돌려주는 위치는 떼고 난 본문 기준으로 옮긴다.
     */
    fun resolve(
        senderId: Long,
        sentContent: String,
        mentions: List<ChatMention>,
        roomMembers: Collection<ChatRoomMember>,
    ): List<ChatMention> {
        if (mentions.isEmpty()) return emptyList()

        val content = sentContent.trim()
        val leadingBlankLength = sentContent.length - sentContent.trimStart().length
        val nicknameById = findMentionableNicknames(senderId, mentions, roomMembers)

        val resolved = mentions
            .map { it.copy(start = it.start - leadingBlankLength, end = it.end - leadingBlankLength) }
            .filter { it.pointsToNicknameIn(content, nicknameById[it.memberId]) }
            .sortedBy { it.start }
            .distinctBy { it.start }
            .take(ChatMention.MAX_PER_MESSAGE)
        if (resolved.size < mentions.size) {
            logger.info { "쓸 수 없는 언급을 뺌: senderId=$senderId requested=${mentions.size} resolved=${resolved.size}" }
        }
        return resolved
    }

    /** 지금 방에 있는 나 아닌 회원만 언급할 수 있다. */
    private fun findMentionableNicknames(
        senderId: Long,
        mentions: List<ChatMention>,
        roomMembers: Collection<ChatRoomMember>,
    ): Map<Long, String> {
        val mentionedIds = mentions.map { it.memberId }.toSet()
        val mentionableIds = roomMembers
            .filter { it.memberId in mentionedIds && it.memberId != senderId && !it.hasLeft }
            .map { it.memberId }
        return memberRepository.findAllById(mentionableIds).associate { it.id to it.nickname }
    }

    /** 닉네임에는 `@`가 없어서(`NicknamePolicy`) 시작이 다른 언급끼리는 자리가 겹치지 않는다. */
    private fun ChatMention.pointsToNicknameIn(content: String, nickname: String?): Boolean =
        nickname != null && start >= 0 && end <= content.length && start < end &&
            content.substring(start, end) == "$MENTION_PREFIX$nickname"

    companion object {
        private const val MENTION_PREFIX = "@"
        private val logger = KotlinLogging.logger {}
    }
}
