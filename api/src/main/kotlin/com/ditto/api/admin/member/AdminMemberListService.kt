package com.ditto.api.admin.member

import com.ditto.api.admin.member.dto.AverageRating
import com.ditto.api.admin.member.dto.MemberListPage
import com.ditto.api.admin.member.dto.MemberListRow
import com.ditto.api.admin.member.dto.MemberSummary
import com.ditto.domain.member.entity.Member
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.memberreport.entity.MemberReportStatus
import com.ditto.domain.memberreport.repository.MemberReportRepository
import com.ditto.domain.review.repository.ReviewAnswerRepository
import com.ditto.domain.sanction.repository.SanctionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 회원 전체 목록. 최근 가입 순으로 나눠 보여 주고, 행마다 받은 평가·신고와 누적 제재를 붙인다. */
@Service
@Transactional(readOnly = true)
class AdminMemberListService(
    private val memberRepository: MemberRepository,
    private val reviewAnswerRepository: ReviewAnswerRepository,
    private val memberReportRepository: MemberReportRepository,
    private val sanctionRepository: SanctionRepository,
) {
    fun countMembersByStatus(): Map<MemberStatus, Long> =
        MemberStatus.entries.associateWith { memberRepository.countByStatus(it) }

    fun getPage(status: MemberStatus?, cursor: Long?): MemberListPage {
        val membersWithOverflowProbe = memberRepository.findLatestMembersWithCursor(status, cursor, PAGE_SIZE + 1)
        val members = membersWithOverflowProbe.take(PAGE_SIZE)
        return MemberListPage(
            rows = toRows(members),
            nextCursor = members.lastOrNull()?.id?.takeIf { membersWithOverflowProbe.size > PAGE_SIZE },
        )
    }

    private fun toRows(members: List<Member>): List<MemberListRow> {
        if (members.isEmpty()) return emptyList()

        val memberIds = members.map { it.id }
        val ratingByMemberId = reviewAnswerRepository.summarizeReceivedRatings(memberIds).associateBy { it.memberId }
        val reportsByMemberId = memberReportRepository.findAllByReportedMemberIdIn(memberIds).groupBy { it.reportedMemberId }
        val strikeCountByMemberId = sanctionRepository.countStrikesByMemberId(memberIds)

        return members.map { member ->
            val reports = reportsByMemberId[member.id].orEmpty()
            MemberListRow(
                member = MemberSummary.of(member),
                receivedRating = ratingByMemberId[member.id]?.let { AverageRating(it.count, it.averageRating) }
                    ?: AverageRating.NONE,
                receivedReportCount = reports.size,
                pendingReportCount = reports.count { it.status == MemberReportStatus.RECEIVED },
                strikeCount = strikeCountByMemberId[member.id] ?: 0,
            )
        }
    }

    companion object {
        const val PAGE_SIZE = 50
    }
}
