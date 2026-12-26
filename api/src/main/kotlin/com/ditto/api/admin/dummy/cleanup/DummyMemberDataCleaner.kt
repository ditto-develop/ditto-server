package com.ditto.api.admin.dummy.cleanup

import com.ditto.api.quizcomment.service.QuizCommentEraser
import com.ditto.api.quizcomment.service.QuizCommentReportPolicy
import com.ditto.domain.intronote.repository.IntroNoteRepository
import com.ditto.domain.member.repository.MemberBlockRepository
import com.ditto.domain.member.repository.MemberNotificationSettingRepository
import com.ditto.domain.member.repository.NicknameReservationRepository
import com.ditto.domain.memberreport.repository.MemberReportImageRepository
import com.ditto.domain.memberreport.repository.MemberReportRepository
import com.ditto.domain.notification.repository.MemberDeviceRepository
import com.ditto.domain.notification.repository.PushSendHistoryRepository
import com.ditto.domain.refreshtoken.repository.RefreshTokenRepository
import com.ditto.domain.sanction.entity.Sanction
import com.ditto.domain.sanction.repository.SanctionRepository
import org.springframework.stereotype.Component

/** 더미 본인의 데이터와, 더미가 낀 신고·차단·제재. 더미가 실회원을 신고해 생긴 제재도 포함한다. */
@Component
class DummyMemberDataCleaner(
    private val memberReportRepository: MemberReportRepository,
    private val memberReportImageRepository: MemberReportImageRepository,
    private val sanctionRepository: SanctionRepository,
    private val memberBlockRepository: MemberBlockRepository,
    private val memberNotificationSettingRepository: MemberNotificationSettingRepository,
    private val nicknameReservationRepository: NicknameReservationRepository,
    private val memberDeviceRepository: MemberDeviceRepository,
    private val pushSendHistoryRepository: PushSendHistoryRepository,
    private val refreshTokenRepository: RefreshTokenRepository,
    private val introNoteRepository: IntroNoteRepository,
    private val quizCommentEraser: QuizCommentEraser,
    private val quizCommentReportPolicy: QuizCommentReportPolicy,
) {
    /** 더미가 신고했거나 신고당한 건. */
    fun findReportIdsWith(dummyIds: Collection<Long>): Set<Long> =
        memberReportRepository.findByReporterIdInOrReportedMemberIdIn(dummyIds, dummyIds).map { it.id }.toSet()

    /** 더미가 받은 제재와, 지울 신고에서 나온 제재. */
    fun findSanctionsWith(dummyIds: Collection<Long>, reportIds: Collection<Long>): List<Sanction> =
        sanctionRepository.findByMemberIdInOrMemberReportIdIn(dummyIds, reportIds)

    /** 더미 신고로 자동으로 가려진 댓글은 남은 신고가 기준 아래로 내려가면 다시 보이게 한다. */
    fun deleteReportsAndSanctions(reportIds: Collection<Long>, sanctionIds: Collection<Long>) {
        val reportedCommentIds = memberReportRepository.findAllById(reportIds).mapNotNull { it.quizCommentId }.toSet()
        val imageIds = memberReportImageRepository.findByMemberReportIdIn(reportIds).map { it.id }
        memberReportImageRepository.deleteAllByIdInBatch(imageIds)
        memberReportRepository.deleteAllByIdInBatch(reportIds)
        sanctionRepository.deleteAllByIdInBatch(sanctionIds)
        quizCommentReportPolicy.unhideIfBelowAutoHideCount(reportedCommentIds)
    }

    /** 차단·알림 설정·닉네임 예약·기기·푸시 발송 이력·리프레시 토큰·소개노트. */
    fun deleteAccountDataOf(dummyIds: Collection<Long>) {
        val blockIds = memberBlockRepository.findByBlockerIdInOrBlockedMemberIdIn(dummyIds, dummyIds).map { it.id }
        memberBlockRepository.deleteAllByIdInBatch(blockIds)
        val settingIds = memberNotificationSettingRepository.findByMemberIdIn(dummyIds).map { it.id }
        memberNotificationSettingRepository.deleteAllByIdInBatch(settingIds)
        val reservationIds = nicknameReservationRepository.findByMemberIdIn(dummyIds).map { it.id }
        nicknameReservationRepository.deleteAllByIdInBatch(reservationIds)
        val deviceIds = memberDeviceRepository.findByMemberIdIn(dummyIds).map { it.id }
        memberDeviceRepository.deleteAllByIdInBatch(deviceIds)
        val pushSendHistoryIds = pushSendHistoryRepository.findByMemberIdIn(dummyIds).map { it.id }
        pushSendHistoryRepository.deleteAllByIdInBatch(pushSendHistoryIds)
        val refreshTokenIds = refreshTokenRepository.findByMemberIdIn(dummyIds).map { it.id }
        refreshTokenRepository.deleteAllByIdInBatch(refreshTokenIds)
        val introNoteIds = introNoteRepository.findByMemberIdIn(dummyIds).map { it.id }
        introNoteRepository.deleteAllByIdInBatch(introNoteIds)
        quizCommentEraser.eraseByMembers(dummyIds)
    }
}
