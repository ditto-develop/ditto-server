package com.ditto.api.user

import com.ditto.api.support.IntegrationTest
import com.ditto.api.user.service.MemberRatingService
import com.ditto.domain.chat.ChatRoomFixture
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.member.entity.Member
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.review.MemberReviewFixture
import com.ditto.domain.review.ReviewAnswerFixture
import com.ditto.domain.review.entity.MeetingStatus
import com.ditto.domain.review.entity.ReviewAnswerContent
import com.ditto.domain.review.repository.MemberReviewRepository
import com.ditto.domain.review.repository.ReviewAnswerRepository
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime
import javax.sql.DataSource

class MemberRatingServiceTest(
    private val memberRatingService: MemberRatingService,
    private val memberRepository: MemberRepository,
    private val memberReviewRepository: MemberReviewRepository,
    private val reviewAnswerRepository: ReviewAnswerRepository,
    private val chatRoomRepository: ChatRoomRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    var memberSequence = 0
    var groupMatchSequence = 1L

    fun saveMemberId(): Long =
        memberRepository.save(Member(nickname = "회원${memberSequence++}").apply { activate() }).id

    fun saveRoomId(ended: Boolean = true): Long {
        val sourceId = groupMatchSequence++
        val room = if (ended) ChatRoomFixture.endedGroup(sourceId) else ChatRoomFixture.group(sourceId)
        return chatRoomRepository.save(room).id
    }

    fun receiveRatings(
        reviewedMemberId: Long,
        vararg ratings: Int,
        chatRoomId: Long = saveRoomId(),
        meetingStatus: MeetingStatus = MeetingStatus.MET,
    ) {
        ratings.forEach { rating ->
            val review = memberReviewRepository.save(
                MemberReviewFixture.create(authorMemberId = saveMemberId(), chatRoomId = chatRoomId),
            )
            val answer = reviewAnswerRepository.save(
                ReviewAnswerFixture.pending(memberReviewId = review.id, reviewedMemberId = reviewedMemberId),
            )
            answer.answer(ReviewAnswerContent.of(meetingStatus, rating, null), LocalDateTime.now())
            reviewAnswerRepository.save(answer)
        }
    }

    fun receiveRating(reviewedMemberId: Long, rating: Int, comment: String?, answeredAt: LocalDateTime) {
        val review = memberReviewRepository.save(
            MemberReviewFixture.create(authorMemberId = saveMemberId(), chatRoomId = saveRoomId()),
        )
        val answer = reviewAnswerRepository.save(
            ReviewAnswerFixture.pending(memberReviewId = review.id, reviewedMemberId = reviewedMemberId),
        )
        answer.answer(ReviewAnswerContent.of(MeetingStatus.MET, rating, comment), answeredAt)
        reviewAnswerRepository.save(answer)
    }

    "평균 별점 반올림" - {
        "3.666…은 3.7로 올린다" {
            val memberId = saveMemberId()
            receiveRatings(memberId, 4, 4, 3)

            memberRatingService.getRatings(memberId).averageScore shouldBe 3.7
        }

        "3.333…은 3.3으로 내린다" {
            val memberId = saveMemberId()
            receiveRatings(memberId, 4, 3, 3)

            memberRatingService.getRatings(memberId).averageScore shouldBe 3.3
        }

        "3.25는 3.3으로 올린다" {
            val memberId = saveMemberId()
            receiveRatings(memberId, 3, 3, 3, 4)

            memberRatingService.getRatings(memberId).averageScore shouldBe 3.3
        }

        "프로필 평균도 반올림된 값이다" {
            val memberId = saveMemberId()
            receiveRatings(memberId, 4, 4, 3)

            memberRatingService.findPublicAverageScore(memberId) shouldBe 3.7
        }
    }

    "코멘트는 코멘트가 있는 평가만 최신순으로 최대 3개 내려준다" {
        val memberId = saveMemberId()
        val base = LocalDateTime.of(2026, 12, 1, 12, 0)
        listOf("첫째", null, "둘째", "  ", "셋째", "넷째").forEachIndexed { day, comment ->
            receiveRating(memberId, rating = 4, comment = comment, answeredAt = base.plusDays(day.toLong()))
        }

        val ratings = memberRatingService.getRatings(memberId)

        ratings.totalCount shouldBe 6
        ratings.ratings.map { it.comment } shouldBe listOf("넷째", "셋째", "둘째")
    }

    "답장이 없었어요는 노쇼로 세지 않는다" {
        val memberId = saveMemberId()
        receiveRatings(memberId, 3, 3, meetingStatus = MeetingStatus.NO_REPLY)
        receiveRatings(memberId, 3, meetingStatus = MeetingStatus.NO_SHOW)

        memberRatingService.getRatings(memberId).noShowCount shouldBe 1
    }

    "아직 열린 방에서 나간 사람이 먼저 쓴 평가는 방이 끝날 때까지 세지 않는다" {
        val memberId = saveMemberId()
        receiveRatings(memberId, 4)
        receiveRatings(memberId, 1, chatRoomId = saveRoomId(ended = false))

        memberRatingService.getRatings(memberId).totalCount shouldBe 1
    }
})
