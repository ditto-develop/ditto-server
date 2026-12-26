package com.ditto.api.userreport.service

import com.ditto.api.quizcomment.service.QuizCommentReportPolicy
import com.ditto.api.setting.service.MemberBlockService
import com.ditto.api.support.image.ImageUploadCategory
import com.ditto.api.support.image.ImageUploadUrlsResponse
import com.ditto.api.support.image.PendingImageStorage
import com.ditto.api.userreport.dto.CreateUserReportRequest
import com.ditto.api.userreport.dto.CreateUserReportResponse
import com.ditto.api.userreport.dto.IssueImageUploadUrlsRequest
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.memberreport.entity.MemberReport
import com.ditto.domain.memberreport.entity.MemberReportImage
import com.ditto.domain.memberreport.entity.MemberReportReason
import com.ditto.domain.memberreport.entity.MemberReportSource
import com.ditto.domain.memberreport.entity.MemberReportStatus
import com.ditto.domain.memberreport.repository.MemberReportImageRepository
import com.ditto.domain.memberreport.repository.MemberReportRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class UserReportService(
    private val memberReportRepository: MemberReportRepository,
    private val memberReportImageRepository: MemberReportImageRepository,
    private val memberRepository: MemberRepository,
    private val memberBlockService: MemberBlockService,
    private val pendingImageStorage: PendingImageStorage,
    private val userReportMetrics: UserReportMetrics,
    private val quizCommentReportPolicy: QuizCommentReportPolicy,
) {

    fun issueImageUploadUrls(memberId: Long, request: IssueImageUploadUrlsRequest): ImageUploadUrlsResponse =
        pendingImageStorage.issueUploadUrls(ImageUploadCategory.USER_REPORT, memberId, request.files)

    @Transactional
    fun submitReport(reporterId: Long, request: CreateUserReportRequest): CreateUserReportResponse {
        val source = MemberReportSource.from(request.source)
        val reasons = request.reasonCodes().map { MemberReportReason.from(it) }.toSet()
        validateCommentMatchesSource(source, request.quizCommentId)
        // 댓글 신고는 신고 시점 원문이 있어야 신고를 만들 수 있어 댓글 조회가 신고 생성보다 먼저다.
        val reportedComment = request.quizCommentId?.let {
            quizCommentReportPolicy.requireReportableComment(reporterId, request.reportedMemberId, it)
        }
        val report = MemberReport.receive(
            reporterId = reporterId,
            reportedMemberId = request.reportedMemberId,
            reasons = reasons,
            source = source,
            detail = request.detail,
            reportedComment = reportedComment,
        )

        validateReportedMemberExists(request.reportedMemberId)
        // 댓글 신고는 댓글마다 받는다. 같은 사람의 다른 댓글을 검토 대기 중에도 신고할 수 있어야 한다.
        if (reportedComment == null) {
            validateNotDuplicated(reporterId, request.reportedMemberId)
        }

        // 신고 화면의 "이 사용자 차단하기"를 체크한 경우에만 차단을 만든다.
        // 댓글 신고는 신고한 사람 화면에서 바로 사라져야 해서 늘 차단한다.
        // 신고와 차단은 별개 기록이라, 이후 신고가 기각돼도 차단은 남는다(내 차단은 내 의사).
        if (request.block || reportedComment != null) {
            memberBlockService.block(reporterId, request.reportedMemberId)
        }

        val saved = memberReportRepository.save(report)
        reportedComment?.let { quizCommentReportPolicy.hideIfReachedAutoHideCount(it.commentId) }
        val images = MemberReportImage.attachAll(
            memberReportId = saved.id,
            objectKeys = pendingImageStorage.toPermanentKeys(request.imageKeys),
        )
        pendingImageStorage.validateUploadedBy(ImageUploadCategory.USER_REPORT, reporterId, request.imageKeys)
        memberReportImageRepository.saveAll(images)
        pendingImageStorage.moveToPermanent(request.imageKeys)
        userReportMetrics.countReceivedAfterCommit(saved)
        return CreateUserReportResponse(id = saved.id)
    }

    private fun validateCommentMatchesSource(source: MemberReportSource, quizCommentId: Long?) {
        val isCommentSource = source == MemberReportSource.QUIZ_COMMENT
        val hasCommentId = quizCommentId != null
        if (isCommentSource != hasCommentId) {
            throw WarnException(ErrorCode.BAD_REQUEST, "퀴즈 결과 댓글 신고는 신고 위치(quiz-comment)와 댓글 ID를 함께 보내고, 다른 신고는 댓글 ID를 비워야 합니다.")
        }
    }

    private fun validateReportedMemberExists(reportedMemberId: Long) {
        if (!memberRepository.existsById(reportedMemberId)) {
            throw WarnException(ErrorCode.NOT_FOUND)
        }
    }

    private fun validateNotDuplicated(reporterId: Long, reportedMemberId: Long) {
        val alreadyReported = memberReportRepository.existsByReporterIdAndReportedMemberIdAndStatus(
            reporterId = reporterId,
            reportedMemberId = reportedMemberId,
            status = MemberReportStatus.RECEIVED,
        )
        if (alreadyReported) {
            throw WarnException(ErrorCode.DUPLICATE_REPORT)
        }
    }
}
