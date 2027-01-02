package com.ditto.api.admin.member

import com.ditto.api.admin.member.dto.MemberReviewList
import com.ditto.api.admin.member.dto.MemberReviewRow
import com.ditto.api.admin.member.dto.MemberReviewsView
import com.ditto.api.admin.member.dto.MemberSummary
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.review.entity.MemberReview
import com.ditto.domain.review.entity.ReviewAnswer
import com.ditto.domain.review.repository.MemberReviewRepository
import com.ditto.domain.review.repository.ReviewAnswerRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 회원 한 명이 받은 평가와 쓴 평가를 원문 그대로 모아 본다. 앱 API 는 누가 쓴 평가인지 내리지 않는다(ADR 0069). */
@Service
@Transactional(readOnly = true)
class AdminMemberReviewService(
    private val memberRepository: MemberRepository,
    private val memberReviewRepository: MemberReviewRepository,
    private val reviewAnswerRepository: ReviewAnswerRepository,
    private val chatRoomRepository: ChatRoomRepository,
) {
    fun getMemberReviews(memberId: Long): MemberReviewsView {
        val member = memberRepository.findById(memberId)
            .orElseThrow { WarnException(ErrorCode.NOT_FOUND, "없는 회원입니다: #$memberId") }

        val receivedAnswers = reviewAnswerRepository.findByReviewedMemberIdIn(listOf(memberId))
        val receivedReviews = memberReviewRepository.findAllById(receivedAnswers.map { it.memberReviewId })
        val writtenReviews = memberReviewRepository.findByAuthorMemberIdIn(listOf(memberId))
        val writtenAnswers = reviewAnswerRepository.findAllByMemberReviewIdInOrderByIdAsc(writtenReviews.map { it.id })

        return MemberReviewsView(
            member = MemberSummary.of(member),
            received = toReviewList(receivedAnswers, receivedReviews) { _, review -> review.authorMemberId },
            written = toReviewList(writtenAnswers, writtenReviews) { answer, _ -> answer.reviewedMemberId },
        )
    }

    private fun toReviewList(
        answers: List<ReviewAnswer>,
        reviews: List<MemberReview>,
        counterpartIdOf: (ReviewAnswer, MemberReview) -> Long,
    ): MemberReviewList {
        val reviewById = reviews.associateBy { it.id }
        val answeredWithReview = answers.filter { it.isAnswered }
            .map { it to reviewById.getValue(it.memberReviewId) }
        val nicknameById = memberRepository
            .findAllById(answeredWithReview.map { (answer, review) -> counterpartIdOf(answer, review) }.distinct())
            .associate { it.id to it.nickname }
        val endedRoomIds = chatRoomRepository.findAllById(answeredWithReview.map { (_, review) -> review.chatRoomId }.distinct())
            .filter { it.isEnded }
            .map { it.id }
            .toSet()

        val rows = answeredWithReview.map { (answer, review) ->
            val counterpartId = counterpartIdOf(answer, review)
            MemberReviewRow(
                counterpartId = counterpartId,
                counterpartNickname = nicknameById[counterpartId],
                matchType = review.matchType,
                weekStartedOn = review.weekStartedOn,
                isRoomEnded = review.chatRoomId in endedRoomIds,
                content = checkNotNull(answer.content()) { "확정된 답인데 내용이 비었다: #${answer.id}" },
                answeredAt = checkNotNull(answer.answeredAt),
            )
        }
        return MemberReviewList(
            rows = rows.sortedByDescending { it.answeredAt },
            pendingCount = answers.count { !it.isAnswered },
        )
    }
}
