package com.ditto.api.admin.member

import com.ditto.api.support.IntegrationTest
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.memberreport.MemberReportFixture
import com.ditto.domain.memberreport.entity.MemberReportStatus
import com.ditto.domain.memberreport.repository.MemberReportRepository
import com.ditto.domain.review.ReviewAnswerFixture
import com.ditto.domain.review.entity.MeetingStatus
import com.ditto.domain.review.entity.ReviewAnswerContent
import com.ditto.domain.review.repository.ReviewAnswerRepository
import com.ditto.domain.sanction.SanctionFixture
import com.ditto.domain.sanction.repository.SanctionRepository
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime
import javax.sql.DataSource

class AdminMemberListServiceTest(
    private val adminMemberListService: AdminMemberListService,
    private val memberRepository: MemberRepository,
    private val reviewAnswerRepository: ReviewAnswerRepository,
    private val memberReportRepository: MemberReportRepository,
    private val sanctionRepository: SanctionRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    val now = LocalDateTime.of(2026, 4, 13, 12, 0)

    fun saveMember(nickname: String, status: MemberStatus = MemberStatus.ACTIVE): Long =
        memberRepository.save(MemberFixture.create(nickname = nickname, email = "$nickname@ex.com", status = status)).id

    fun saveReceivedRating(memberId: Long, reviewId: Long, rating: Int) {
        val answer = ReviewAnswerFixture.pending(memberReviewId = reviewId, reviewedMemberId = memberId)
        answer.answer(ReviewAnswerContent.of(MeetingStatus.CHAT_ONLY, rating, null), now)
        reviewAnswerRepository.save(answer)
    }

    "getPage" - {
        "최근 가입 순으로 한 쪽씩 주고, 마지막 쪽이면 nextCursor 가 없다" {
            val memberIds = (1..AdminMemberListService.PAGE_SIZE + 1).map { saveMember("member$it") }

            val firstPage = adminMemberListService.getPage(status = null, cursor = null)
            val lastPage = adminMemberListService.getPage(status = null, cursor = firstPage.nextCursor)

            firstPage.rows.map { it.member.memberId } shouldBe memberIds.drop(1).reversed()
            lastPage.rows.map { it.member.memberId } shouldBe listOf(memberIds.first())
            lastPage.nextCursor.shouldBeNull()
        }

        "회원 수가 한 쪽과 꼭 맞으면 다음 쪽이 없다" {
            repeat(AdminMemberListService.PAGE_SIZE) { saveMember("member$it") }

            adminMemberListService.getPage(status = null, cursor = null).nextCursor.shouldBeNull()
        }

        "행마다 받은 평가·받은 신고·누적 제재를 그 회원 것만 붙인다" {
            val quietId = saveMember("조용회원")
            val memberId = saveMember("대상회원")
            saveReceivedRating(memberId, reviewId = 1L, rating = 5)
            saveReceivedRating(memberId, reviewId = 2L, rating = 2)
            memberReportRepository.save(MemberReportFixture.create(reporterId = quietId, reportedMemberId = memberId))
            val reviewed = memberReportRepository.save(MemberReportFixture.create(reporterId = quietId, reportedMemberId = memberId))
            memberReportRepository.completeReview(reviewed.id, MemberReportStatus.REJECTED, 99L, "관리자", now, null)
            sanctionRepository.save(SanctionFixture.create(memberId = memberId))

            val (row, quietRow) = adminMemberListService.getPage(status = null, cursor = null).rows

            row.member.memberId shouldBe memberId
            row.receivedRating.count shouldBe 2L
            row.receivedRating.text shouldBe "3.5"
            row.receivedReportCount shouldBe 2
            row.pendingReportCount shouldBe 1
            row.strikeCount shouldBe 1
            quietRow.receivedRating.text.shouldBeNull()
            quietRow.receivedReportCount shouldBe 0
            quietRow.strikeCount shouldBe 0
        }

        "상태로 거르고, 맞는 회원이 없으면 빈 쪽이다" {
            saveMember("정상회원")
            val bannedId = saveMember("차단회원", MemberStatus.BANNED)

            adminMemberListService.getPage(MemberStatus.BANNED, cursor = null).rows.map { it.member.memberId } shouldBe listOf(bannedId)
            adminMemberListService.getPage(MemberStatus.LEFT, cursor = null).rows.shouldBeEmpty()
        }
    }

    "countMembersByStatus 는 회원이 없는 상태도 0으로 채운다" {
        saveMember("정상회원")
        saveMember("미완료회원", MemberStatus.PENDING)

        adminMemberListService.countMembersByStatus() shouldBe mapOf(
            MemberStatus.PENDING to 1L,
            MemberStatus.ACTIVE to 1L,
            MemberStatus.SUSPENDED to 0L,
            MemberStatus.BANNED to 0L,
            MemberStatus.LEFT to 0L,
        )
    }
})
