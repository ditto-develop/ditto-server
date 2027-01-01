package com.ditto.api.admin.member

import com.ditto.api.support.IntegrationTest
import com.ditto.common.exception.WarnException
import com.ditto.domain.chat.ChatRoomFixture
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.review.MemberReviewFixture
import com.ditto.domain.review.ReviewAnswerFixture
import com.ditto.domain.review.entity.MeetingStatus
import com.ditto.domain.review.entity.ReviewAnswerContent
import com.ditto.domain.review.repository.MemberReviewRepository
import com.ditto.domain.review.repository.ReviewAnswerRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime
import javax.sql.DataSource

private val ANSWERED_AT = LocalDateTime.of(2026, 4, 13, 12, 0)
private const val DELETED_MEMBER_ID = 99999L

class AdminMemberReviewServiceTest(
    private val adminMemberReviewService: AdminMemberReviewService,
    private val memberRepository: MemberRepository,
    private val memberReviewRepository: MemberReviewRepository,
    private val reviewAnswerRepository: ReviewAnswerRepository,
    private val chatRoomRepository: ChatRoomRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    var nextGroupMatchId = 1L

    fun saveMember(nickname: String): Long =
        memberRepository.save(
            MemberFixture.create(nickname = nickname, email = "$nickname@ex.com", status = MemberStatus.ACTIVE),
        ).id

    fun saveGroupRoom(ended: Boolean = true): Long {
        val sourceId = nextGroupMatchId++
        val room = if (ended) ChatRoomFixture.endedGroup(sourceId) else ChatRoomFixture.group(sourceId)
        return chatRoomRepository.save(room).id
    }

    fun saveReview(
        authorId: Long,
        targetId: Long,
        content: ReviewAnswerContent?,
        roomId: Long = saveGroupRoom(),
        answeredAt: LocalDateTime = ANSWERED_AT,
    ) {
        val review = memberReviewRepository.save(
            MemberReviewFixture.create(authorMemberId = authorId, chatRoomId = roomId, matchType = ChatRoomType.GROUP),
        )
        val answer = ReviewAnswerFixture.pending(memberReviewId = review.id, reviewedMemberId = targetId)
        content?.let { answer.answer(it, answeredAt) }
        reviewAnswerRepository.save(answer)
    }

    "getMemberReviews" - {
        "받은 평가는 쓴 사람과 원문을 최근에 낸 순으로 담고, 내지 않은 평가는 수만 센다" {
            val memberId = saveMember("대상회원")
            val kindId = saveMember("친절회원")
            val coldId = saveMember("냉정회원")
            val cold = ReviewAnswerContent.of(MeetingStatus.NO_REPLY, 1, "답장이 없었어요")
            saveReview(kindId, memberId, ReviewAnswerContent.of(MeetingStatus.CHAT_ONLY, 5, null))
            saveReview(coldId, memberId, cold, answeredAt = ANSWERED_AT.plusHours(1))
            saveReview(saveMember("미제출회원"), memberId, content = null)

            val received = adminMemberReviewService.getMemberReviews(memberId).received

            received.rows.map { it.counterpartNickname } shouldBe listOf("냉정회원", "친절회원")
            received.rows.first().counterpartId shouldBe coldId
            received.rows.first().content shouldBe cold
            received.rows.first().matchType shouldBe ChatRoomType.GROUP
            received.rating.text shouldBe "3.0"
            received.pendingCount shouldBe 1
        }

        "쓴 평가는 평가 대상을 상대로 담고, 받은 평가와 섞이지 않는다" {
            val memberId = saveMember("대상회원")
            val otherId = saveMember("상대회원")
            saveReview(memberId, otherId, ReviewAnswerContent.of(MeetingStatus.CONTACT_EXCHANGED, 4, "좋았어요"))
            saveReview(memberId, saveMember("남은상대"), content = null)

            val view = adminMemberReviewService.getMemberReviews(memberId)

            view.received.rows.shouldBeEmpty()
            view.received.pendingCount shouldBe 0
            view.written.rows.single().counterpartId shouldBe otherId
            view.written.rows.single().content.comment shouldBe "좋았어요"
            view.written.pendingCount shouldBe 1
        }

        "열린 방에서 나간 사람이 먼저 쓴 평가도 담고, 방이 끝나지 않았다고 알린다" {
            val memberId = saveMember("대상회원")
            val content = ReviewAnswerContent.of(MeetingStatus.CHAT_ONLY, 3, null)
            saveReview(saveMember("나간회원"), memberId, content, roomId = saveGroupRoom(ended = false))
            saveReview(saveMember("끝난회원"), memberId, content, answeredAt = ANSWERED_AT.minusHours(1))

            adminMemberReviewService.getMemberReviews(memberId).received.rows
                .map { it.counterpartNickname to it.isRoomEnded } shouldBe listOf("나간회원" to false, "끝난회원" to true)
        }

        "회원 행이 지워진 상대는 닉네임 없이 ID 만 남긴다" {
            val memberId = saveMember("대상회원")
            saveReview(DELETED_MEMBER_ID, memberId, ReviewAnswerContent.of(MeetingStatus.CHAT_ONLY, 3, null))

            val row = adminMemberReviewService.getMemberReviews(memberId).received.rows.single()

            row.counterpartId shouldBe DELETED_MEMBER_ID
            row.counterpartNickname.shouldBeNull()
        }

        "없는 회원이면 예외" {
            shouldThrow<WarnException> { adminMemberReviewService.getMemberReviews(DELETED_MEMBER_ID) }
        }
    }
})
