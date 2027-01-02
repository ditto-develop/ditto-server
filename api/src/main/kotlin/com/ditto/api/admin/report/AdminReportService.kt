package com.ditto.api.admin.report

import com.ditto.api.admin.report.dto.MemberReportsView
import com.ditto.api.admin.report.dto.ReportDetailView
import com.ditto.api.admin.report.dto.ReportListItem
import com.ditto.api.admin.report.dto.ReportedCommentView
import com.ditto.api.admin.report.dto.ReportedSummary
import com.ditto.api.admin.report.dto.ReporterSummary
import com.ditto.api.admin.report.dto.ReviewSummary
import com.ditto.api.admin.report.dto.SanctionHistoryItem
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.memberreport.entity.MemberReport
import com.ditto.domain.memberreport.entity.MemberReportStatus
import com.ditto.domain.memberreport.repository.MemberReportImageRepository
import com.ditto.domain.memberreport.repository.MemberReportRepository
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import com.ditto.domain.sanction.repository.SanctionRepository
import com.ditto.infrastructure.storage.ObjectStorage
import java.time.Duration
import java.time.LocalDateTime
import kotlin.jvm.optionals.getOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AdminReportService(
    private val memberReportRepository: MemberReportRepository,
    private val memberReportImageRepository: MemberReportImageRepository,
    private val memberRepository: MemberRepository,
    private val sanctionRepository: SanctionRepository,
    private val objectStorage: ObjectStorage,
    private val quizCommentRepository: QuizCommentRepository,
) {

    @Transactional(readOnly = true)
    fun countReportsByStatus(): Map<MemberReportStatus, Long> =
        MemberReportStatus.entries.associateWith { memberReportRepository.countByStatus(it) }

    @Transactional(readOnly = true)
    fun countReceivedReports(): Long = memberReportRepository.countByStatus(MemberReportStatus.RECEIVED)

    @Transactional(readOnly = true)
    fun countOverdueReports(now: LocalDateTime): Long =
        memberReportRepository.countByStatusAndCreatedAtBefore(MemberReportStatus.RECEIVED, now.minus(REVIEW_SLA))

    @Transactional(readOnly = true)
    fun listReports(status: MemberReportStatus, now: LocalDateTime): List<ReportListItem> {
        return toListItems(memberReportRepository.findAllByStatusOrderByCreatedAtAsc(status), now)
    }

    /** 회원이 받은 신고와 보낸 신고를 처리 상태와 상관없이 최근 접수 순으로. */
    @Transactional(readOnly = true)
    fun listReportsOfMember(memberId: Long, now: LocalDateTime): MemberReportsView {
        val memberIds = listOf(memberId)
        val reports = memberReportRepository.findByReporterIdInOrReportedMemberIdIn(memberIds, memberIds)
            .sortedByDescending { it.id }
        val (receivedReports, filedReports) = toListItems(reports, now).partition { it.reportedMemberId == memberId }
        return MemberReportsView(receivedReports, filedReports)
    }

    private fun toListItems(reports: List<MemberReport>, now: LocalDateTime): List<ReportListItem> {
        val nicknames = findNicknames(reports.flatMap { listOf(it.reporterId, it.reportedMemberId) })

        return reports.map { report ->
            val elapsed = Duration.between(report.createdAt, now)
            ReportListItem(
                id = report.id,
                reasonDescriptions = report.reasons.map { it.description },
                isSevere = report.reasons.any { it.isSevere },
                reporterId = report.reporterId,
                reporterNickname = nicknames[report.reporterId] ?: deletedMemberLabel(report.reporterId),
                isReporterDeleted = report.reporterId !in nicknames,
                reportedMemberId = report.reportedMemberId,
                reportedNickname = nicknames[report.reportedMemberId] ?: deletedMemberLabel(report.reportedMemberId),
                isReportedDeleted = report.reportedMemberId !in nicknames,
                statusDescription = report.status.description,
                received = report.status == MemberReportStatus.RECEIVED,
                createdAt = report.createdAt,
                elapsedText = formatElapsed(elapsed),
                overdue = report.status == MemberReportStatus.RECEIVED && elapsed > REVIEW_SLA,
                isQuizCommentReport = report.isQuizCommentReport,
            )
        }
    }

    @Transactional(readOnly = true)
    fun getReportDetail(id: Long, now: LocalDateTime): ReportDetailView {
        val report = memberReportRepository.findById(id).getOrNull()
            ?: throw WarnException(ErrorCode.NOT_FOUND, "없는 신고입니다: #$id")
        val nicknames = nicknamesOf(listOf(report.reporterId, report.reportedMemberId))
        val elapsed = Duration.between(report.createdAt, now)

        return ReportDetailView(
            id = report.id,
            reasonDescriptions = report.reasons.map { it.description },
            isSevere = report.reasons.any { it.isSevere },
            guidelines = report.reasons.map { it.guideline },
            sourceDescription = report.source.description,
            detail = report.detail,
            createdAt = report.createdAt,
            elapsedText = formatElapsed(elapsed),
            overdue = report.status == MemberReportStatus.RECEIVED && elapsed > REVIEW_SLA,
            received = report.status == MemberReportStatus.RECEIVED,
            reporter = reporterSummary(report, nicknames.getValue(report.reporterId)),
            reported = reportedSummary(report, nicknames.getValue(report.reportedMemberId)),
            imageUrls = imageViewUrls(report.id),
            review = reviewSummary(report),
            reportedComment = reportedCommentOf(report),
        )
    }

    /** 신고된 댓글을 가리거나 다시 보이게 한다. 지운 댓글이면 거부한다. */
    @Transactional
    fun changeCommentVisibility(reportId: Long, hidden: Boolean) {
        val comment = requireReportedComment(reportId)
        if (hidden) comment.hide() else comment.unhide()
    }

    /** 원문을 비우고 "삭제된 댓글"로 바꾼다. 신고 행의 원문은 남고, 되돌릴 수 없다. */
    @Transactional
    fun deleteComment(reportId: Long) {
        requireReportedComment(reportId).erase()
    }

    private fun requireReportedComment(reportId: Long): QuizComment {
        val report = memberReportRepository.findById(reportId).getOrNull()
            ?: throw WarnException(ErrorCode.NOT_FOUND, "없는 신고입니다: #$reportId")
        val commentId = report.quizCommentId ?: throw WarnException(ErrorCode.BAD_REQUEST, "댓글 신고가 아닙니다: #$reportId")
        val comment = quizCommentRepository.findWithLockById(commentId)
            ?: throw WarnException(ErrorCode.NOT_FOUND, "퀴즈셋이 삭제돼 댓글이 없습니다: #$commentId")
        if (comment.isDeleted) {
            throw WarnException(ErrorCode.BAD_REQUEST, "이미 지워진 댓글입니다: #$commentId")
        }
        return comment
    }

    private fun reportedCommentOf(report: MemberReport): ReportedCommentView? {
        val commentId = report.quizCommentId ?: return null
        val comment = quizCommentRepository.findById(commentId).getOrNull()
        return ReportedCommentView(
            commentId = commentId,
            content = report.reportedContent.orEmpty(),
            isHidden = comment?.isHidden == true,
            isDeleted = comment == null || comment.isDeleted,
            reportCount = memberReportRepository.countByQuizCommentId(commentId),
        )
    }

    private fun reporterSummary(report: MemberReport, nickname: String) = ReporterSummary(
        memberId = report.reporterId,
        nickname = nickname,
        totalReportCount = memberReportRepository.countByReporterId(report.reporterId),
        abusiveRejectedCount = memberReportRepository.countByReporterIdAndStatus(
            report.reporterId,
            MemberReportStatus.REJECTED_ABUSIVE,
        ),
    )

    private fun reportedSummary(report: MemberReport, nickname: String): ReportedSummary {
        val sanctions = sanctionRepository.findAllByMemberIdOrderByIdDesc(report.reportedMemberId)
        return ReportedSummary(
            memberId = report.reportedMemberId,
            nickname = nickname,
            memberStatus = memberRepository.findById(report.reportedMemberId).getOrNull()?.status,
            recommendedStrike = sanctionRepository.countStrikes(report.reportedMemberId) + 1,
            sanctions = sanctions.map { sanction ->
                SanctionHistoryItem(
                    levelDescription = sanction.level.description,
                    originDescription = sanction.origin.description,
                    statusDescription = sanction.status.description,
                    startsAt = sanction.startsAt,
                    endsAt = sanction.endsAt,
                    creatorName = sanction.creatorName,
                    note = sanction.note,
                )
            },
        )
    }

    private fun imageViewUrls(reportId: Long): List<String> =
        memberReportImageRepository.findAllByMemberReportIdOrderByDisplayOrder(reportId)
            .map { objectStorage.issueViewUrl(it.objectKey) }

    private fun reviewSummary(report: MemberReport): ReviewSummary? {
        if (report.status == MemberReportStatus.RECEIVED) return null
        return ReviewSummary(
            statusDescription = report.status.description,
            rejectedAsFalseReport = report.status == MemberReportStatus.REJECTED_ABUSIVE,
            reviewerName = report.reviewerName,
            reviewedAt = report.reviewedAt,
            note = report.reviewNote,
        )
    }

    private fun nicknamesOf(memberIds: List<Long>): Map<Long, String> {
        val found = findNicknames(memberIds)
        return memberIds.associateWith { found[it] ?: deletedMemberLabel(it) }
    }

    /** 회원 행이 지워진 회원은 키가 없다. */
    private fun findNicknames(memberIds: List<Long>): Map<Long, String> =
        memberRepository.findAllById(memberIds.distinct()).associate { it.id to it.nickname }

    private fun deletedMemberLabel(memberId: Long): String = "(탈퇴한 회원 #$memberId)"

    // 시간 조정을 접수보다 앞 시각으로 걸면 음수가 된다.
    private fun formatElapsed(elapsed: Duration): String {
        if (elapsed.isNegative) return "방금 접수"
        val days = elapsed.toDays()
        val hours = elapsed.toHours() % 24
        val minutes = elapsed.toMinutes() % 60
        return when {
            days > 0 -> "${days}일 ${hours}시간 경과"
            hours > 0 -> "${hours}시간 ${minutes}분 경과"
            else -> "${minutes}분 경과"
        }
    }

    companion object {
        // 기획: 신고는 24시간 내 관리자 수동 검토 — 초과 시 목록에서 강조한다.
        private val REVIEW_SLA = Duration.ofHours(24)
    }
}
