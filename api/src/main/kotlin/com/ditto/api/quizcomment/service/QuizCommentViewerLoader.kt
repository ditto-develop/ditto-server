package com.ditto.api.quizcomment.service

import com.ditto.domain.member.repository.MemberBlockRepository
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quizcomment.entity.QuizComment
import org.springframework.stereotype.Component

@Component
class QuizCommentViewerLoader(
    private val memberRepository: MemberRepository,
    private val memberBlockRepository: MemberBlockRepository,
) {

    fun load(viewerId: Long, comments: Collection<QuizComment>): QuizCommentViewer {
        val authorIds = comments.map { it.memberId }.toSet()
        return QuizCommentViewer(
            viewerId = viewerId,
            blockedMemberIds = findBlockedMemberIds(viewerId),
            authorById = memberRepository.findAllById(authorIds).associateBy { it.id },
        )
    }

    private fun findBlockedMemberIds(viewerId: Long): Set<Long> =
        memberBlockRepository.findAllInvolving(listOf(viewerId))
            .mapNotNull { it.counterpartOf(viewerId) }
            .toSet()
}
