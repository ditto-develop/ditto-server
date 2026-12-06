package com.ditto.api.user.service

import com.ditto.api.user.dto.MyRatingItem
import com.ditto.api.user.dto.MyRatingsResponse
import com.ditto.domain.review.entity.MeetingStatus
import com.ditto.domain.review.repository.ReviewAnswerRepository
import java.math.BigDecimal
import java.math.RoundingMode
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * "받은 평가" 집계. 내 프로필(`/users/me/ratings`)과 타인 프로필(`/users/{id}/ratings`)이 같은 값을 봐야 하므로
 * 계산과 공개 기준을 여기 한 곳에 둔다 — 화면마다 기준이 달라지면 같은 회원의 평점이 두 갈래가 된다.
 */
@Service
class MemberRatingService(
    private val reviewAnswerRepository: ReviewAnswerRepository,
) {

    @Transactional(readOnly = true)
    fun getRatings(memberId: Long): MyRatingsResponse {
        val received = reviewAnswerRepository
            .findAllAnsweredInEndedRoomsByReviewedMemberId(memberId)
        val totalCount = received.size.toLong()

        // 공개 기준 미달이면 총 건수만 알린다 — 화면이 평균·코멘트·노쇼를 렌더하지 않는다.
        if (totalCount < PUBLIC_THRESHOLD) {
            return MyRatingsResponse(
                averageScore = 0.0,
                totalCount = totalCount,
                publicThreshold = PUBLIC_THRESHOLD,
                noShowCount = 0,
                ratings = emptyList(),
            )
        }

        return MyRatingsResponse(
            averageScore = roundToOneDecimal(received.mapNotNull { it.rating }.average()),
            totalCount = totalCount,
            publicThreshold = PUBLIC_THRESHOLD,
            noShowCount = received.count { it.meetingStatus == MeetingStatus.NO_SHOW }.toLong(),
            // 화면은 코멘트를 최신순 최대 3개만 보여 준다. 나머지 코멘트는 내려보내지 않는다(조회가 최신순이다).
            ratings = received
                .filter { !it.comment.isNullOrBlank() }
                .take(VISIBLE_COMMENT_COUNT)
                .map { answer ->
                    MyRatingItem(
                        comment = answer.comment,
                        // 확정 평가만 조회했으므로 answeredAt은 항상 존재한다.
                        createdAt = answer.answeredAt!!,
                    )
                },
        )
    }

    /**
     * 성사 전 후보에게 보여 줄 요약본 — 평균 점수와 평가 건수까지만 남긴다.
     * 개별 코멘트와 노쇼 횟수는 "누가 무엇을 겪었는지"에 가까워 성사 후로 미룬다.
     * 공개 기준(3건) 판정은 [getRatings]가 이미 했으므로 여기서 다시 세지 않는다.
     */
    @Transactional(readOnly = true)
    fun getRatingsSummary(memberId: Long): MyRatingsResponse =
        getRatings(memberId).copy(noShowCount = null, ratings = emptyList())

    /**
     * 프로필 카드에 실을 평균 별점. 공개 기준 미달이면 null이다 —
     * 평가 카드가 "평가가 충분하지 않아요"인데 프로필 상단에만 점수가 뜨면 안 된다.
     */
    @Transactional(readOnly = true)
    fun findPublicAverageScore(memberId: Long): Double? =
        getRatings(memberId).takeIf { it.totalCount >= PUBLIC_THRESHOLD }?.averageScore

    /** 3.6666… 같은 값이 그대로 내려가지 않게 한다. */
    private fun roundToOneDecimal(score: Double): Double =
        BigDecimal.valueOf(score).setScale(1, RoundingMode.HALF_UP).toDouble()

    companion object {
        /** 받은 평가 공개 기준 — 3건 미만이면 "평가가 충분하지 않아요"를 노출한다. */
        const val PUBLIC_THRESHOLD = 3

        /** 받은 평가 카드에 보이는 코멘트 수 — 최신순 */
        const val VISIBLE_COMMENT_COUNT = 3
    }
}
