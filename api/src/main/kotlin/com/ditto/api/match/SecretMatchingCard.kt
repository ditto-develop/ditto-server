package com.ditto.api.match

import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.quiz.entity.QuizProgress
import com.ditto.domain.quiz.entity.QuizProgressStatus
import com.ditto.domain.quiz.entity.QuizSet
import com.ditto.domain.system.OperationWeek
import java.time.LocalDateTime

/** 홈 시크릿 매칭 카드 종류. 화면 ID 는 기획서 기준이다. */
enum class SecretMatchingState {
    /** 카드 없음 */
    NONE,

    /** SM-01 */
    ELIGIBLE,

    /** SM-02 */
    WAITING,

    /** SM-03 */
    AUTO_ENTERED,

    /** SM-06 으로 보낸다 */
    SECRET_RESULT,

    /** SM-04. 1:1 을 안 풀었으면 [SecretMatchingCard.canTakeQuiz] 로 기록용 퀴즈를 연다(ADR 0061) */
    ENDED,
}

/** 플래그가 켜져 있고 이번 주 활성 1:1 셋이 있을 때 카드를 정하는 데 필요한 사실. 모두 [now] 기준 [week] 것이다. */
data class SecretMatchingFacts(
    val now: LocalDateTime,
    val week: OperationWeek,
    val oneToOneQuizSet: QuizSet,
    val oneToOneProgress: QuizProgress?,
    /** 1:1 로 성사되지 않았으면 null */
    val oneToOneMatchState: OneToOneMatchState?,
    /** 그룹 퀴즈를 완주하지 않았으면 null */
    val groupMatchingStatus: GroupMatchingStatus?,
    val isUnderWarningSanction: Boolean,
    /** 받은 시크릿 후보가 어느 라운드에서 왔는지. 정규는 넣지 않는다. */
    val secretCandidateOrigins: Set<CandidateOrigin>,
)

/**
 * 홈 시크릿 매칭 카드와 FE 가 "금/토요일" 문구를 고를 다음 라운드 시각.
 *
 * [canTakeQuiz] 는 이 카드에서 이번 주 1:1 퀴즈 버튼을 띄울지다. ELIGIBLE 이거나, 안 푼 채 ENDED 가 됐을 때만 참이다
 * (응답 기간에는 카드가 NONE 이라 늘 거짓이다).
 * ENDED 뒤에 푼 답은 남은 라운드가 없어 매칭되지 않고 퀴즈 기록에만 남는다(ADR 0061).
 */
data class SecretMatchingCard(
    val state: SecretMatchingState,
    val nextRoundAt: LocalDateTime?,
    val canTakeQuiz: Boolean = false,
) {
    companion object {
        // 조건이 겹치므로 위에서부터 빠져나가는 순서가 곧 규칙이다.
        fun determine(facts: SecretMatchingFacts): SecretMatchingCard {
            if (facts.now <= facts.oneToOneQuizSet.endDate) return none()
            val matchState = facts.oneToOneMatchState
            if (matchState is OneToOneMatchState.InRoom) return none()
            if (facts.groupMatchingStatus == GroupMatchingStatus.JOINED_GROUP) return none()
            if (facts.isUnderWarningSanction) return none()
            if (facts.hasSecretCandidatesToMatch()) return facts.cardWithNextRound(SecretMatchingState.SECRET_RESULT)
            if (matchState is OneToOneMatchState.RoomEnded) return roomEndedCard(facts, matchState.endedAt)

            val progress = facts.oneToOneProgress
            if (progress?.status == QuizProgressStatus.COMPLETED) return completedCard(facts, progress)
            return unfinishedCard(facts)
        }

        fun none() = SecretMatchingCard(SecretMatchingState.NONE, null)

        // 마지막 라운드 정각이나 그 뒤에 방이 끝났으면 다시 들어갈 라운드가 없어서 카드를 띄우지 않는다.
        private fun roomEndedCard(facts: SecretMatchingFacts, endedAt: LocalDateTime): SecretMatchingCard {
            if (SecretMatchingSchedule.nextRoundAfter(facts.week, endedAt) == null) return none()
            if (facts.isBeforeLastRound()) return facts.cardWithNextRound(SecretMatchingState.AUTO_ENTERED)
            return ended()
        }

        private fun completedCard(facts: SecretMatchingFacts, progress: QuizProgress): SecretMatchingCard {
            facts.ownRoundAtIfWaiting(progress)?.let { return SecretMatchingCard(SecretMatchingState.WAITING, it) }
            if (facts.isBeforeLastRound()) return facts.cardWithNextRound(SecretMatchingState.AUTO_ENTERED)
            return ended()
        }

        private fun unfinishedCard(facts: SecretMatchingFacts): SecretMatchingCard {
            if (!facts.canTakeOneToOne()) return none()
            if (facts.isBeforeLastRound()) {
                return facts.cardWithNextRound(SecretMatchingState.ELIGIBLE).copy(canTakeQuiz = true)
            }
            return ended(canTakeQuiz = true)
        }

        private fun ended(canTakeQuiz: Boolean = false) = SecretMatchingCard(SecretMatchingState.ENDED, null, canTakeQuiz)

        // 성사 방이 끝난 사람은 끝나기 전 라운드의 후보와 다시 성사될 수 없어서 그 후보는 세지 않는다.
        private fun SecretMatchingFacts.hasSecretCandidatesToMatch(): Boolean =
            secretCandidateOrigins.any { oneToOneMatchState.canMatchCandidateFrom(it, week) }

        // 늦게 완주했으면 완주 뒤 첫 라운드가 자기 라운드다. 라운드 풀의 isCompletedBefore 와 같은 기준이다.
        private fun SecretMatchingFacts.ownRoundAtIfWaiting(progress: QuizProgress): LocalDateTime? {
            if (!progress.isCompletedLate(oneToOneQuizSet.endDate)) return null
            val completedAt = progress.completedAt ?: return null
            return SecretMatchingSchedule.nextRoundAfter(week, completedAt)?.takeIf { now < it }
        }

        // 그룹을 완주하지 않았으면 그룹 상태와 상관없다.
        private fun SecretMatchingFacts.canTakeOneToOne(): Boolean =
            groupMatchingStatus?.canTakeOneToOne(week, now) ?: true

        private fun SecretMatchingFacts.isBeforeLastRound(): Boolean =
            now < SecretMatchingSchedule.lastRoundStartsAt(week)

        private fun SecretMatchingFacts.cardWithNextRound(state: SecretMatchingState) =
            SecretMatchingCard(state, SecretMatchingSchedule.nextRoundAfter(week, now))
    }
}
