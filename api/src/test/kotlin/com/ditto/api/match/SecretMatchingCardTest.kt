package com.ditto.api.match

import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.quiz.QuizProgressFixture
import com.ditto.domain.quiz.QuizSetFixture
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.entity.QuizProgress
import com.ditto.domain.system.OperationWeek
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalDateTime

class SecretMatchingCardTest : FreeSpec({
    // 2026-11-16(월) 시작 주. 응답 마감 수 23:59:59, 그룹 응답 마감 금 00:00, 라운드 금·토 20:00.
    val week = OperationWeek(LocalDate.of(2026, 11, 16))
    val responseDeadline = LocalDateTime.of(2026, 11, 18, 23, 59, 59)
    val thursday = LocalDateTime.of(2026, 11, 19, 12, 0)
    val friday = LocalDateTime.of(2026, 11, 20, 12, 0)
    val firstRound = LocalDateTime.of(2026, 11, 20, 20, 0)
    val secondRound = LocalDateTime.of(2026, 11, 21, 20, 0)
    val oneToOneQuizSet = QuizSetFixture.create(
        startDate = week.startedOn.atStartOfDay(),
        endDate = responseDeadline,
        matchingType = MatchingType.ONE_TO_ONE,
    )

    fun progressCompletedAt(time: LocalDateTime): QuizProgress =
        QuizProgressFixture.create(totalCount = 1).apply { recordAnswer(time) }

    fun inProgress(): QuizProgress = QuizProgressFixture.create(totalCount = 2).apply { recordAnswer() }

    fun progressCompletedWithoutTime(): QuizProgress =
        QuizProgressFixture.create(totalCount = 1).apply { recordAnswer() }

    fun facts(
        now: LocalDateTime,
        oneToOneProgress: QuizProgress? = null,
        oneToOneMatchState: OneToOneMatchState? = null,
        groupMatchingStatus: GroupMatchingStatus? = null,
        isUnderWarningSanction: Boolean = false,
        secretCandidateOrigins: Set<CandidateOrigin> = emptySet(),
    ) = SecretMatchingFacts(
        now = now,
        week = week,
        oneToOneQuizSet = oneToOneQuizSet,
        oneToOneProgress = oneToOneProgress,
        oneToOneMatchState = oneToOneMatchState,
        groupMatchingStatus = groupMatchingStatus,
        isUnderWarningSanction = isUnderWarningSanction,
        secretCandidateOrigins = secretCandidateOrigins,
    )

    fun cardOf(facts: SecretMatchingFacts) = SecretMatchingCard.determine(facts)

    val firstRoundCandidates = setOf(CandidateOrigin.SECRET_FIRST)

    "카드를 띄우지 않는 경우" - {
        "응답 마감까지는 NONE 이다" {
            cardOf(facts(responseDeadline)) shouldBe SecretMatchingCard(SecretMatchingState.NONE, null)
        }

        "1:1 성사 방에 있거나, 성사된 그룹 방에 있거나, 경고 제재 중이면 시크릿 후보가 있어도 NONE 이다" {
            listOf(
                facts(
                    secondRound,
                    oneToOneMatchState = OneToOneMatchState.InRoom(partnerId = 2L),
                    secretCandidateOrigins = firstRoundCandidates,
                ),
                facts(
                    secondRound,
                    groupMatchingStatus = GroupMatchingStatus.JOINED_GROUP,
                    secretCandidateOrigins = firstRoundCandidates,
                ),
                facts(secondRound, isUnderWarningSanction = true, secretCandidateOrigins = firstRoundCandidates),
            ).forEach { cardOf(it).state shouldBe SecretMatchingState.NONE }
        }

        "1:1 을 안 푼 그룹 완주자는 그룹 응답 마감까지 기다려야 하는 상태면 목요일에 NONE 이다" {
            listOf(
                GroupMatchingStatus.NO_CANDIDATE_GROUPS,
                GroupMatchingStatus.NOT_RESPONDED,
                GroupMatchingStatus.WAITING_FOR_GROUP,
            ).forEach { cardOf(facts(thursday, groupMatchingStatus = it)).state shouldBe SecretMatchingState.NONE }
        }

        "성사된 그룹에 수락한 그룹 완주자는 그룹 응답 마감 뒤에도 NONE 이다" {
            cardOf(facts(friday, groupMatchingStatus = GroupMatchingStatus.JOINED_GROUP)).state shouldBe
                SecretMatchingState.NONE
        }

        "자동 참여 전인 미응답 그룹 완주자는 그룹 응답 마감 뒤에도 NONE 이다" {
            cardOf(facts(friday, groupMatchingStatus = GroupMatchingStatus.NOT_RESPONDED)).state shouldBe
                SecretMatchingState.NONE
        }
    }

    "1:1 을 완주하지 않은 회원" - {
        "목요일부터 토 20:00 전까지 ELIGIBLE 이고 다음 라운드 시각을 준다" {
            cardOf(facts(thursday)) shouldBe SecretMatchingCard(SecretMatchingState.ELIGIBLE, firstRound, canTakeQuiz = true)
            cardOf(facts(firstRound, oneToOneProgress = inProgress())) shouldBe
                SecretMatchingCard(SecretMatchingState.ELIGIBLE, secondRound, canTakeQuiz = true)
        }

        "후보 그룹을 받지 못했거나 거절한 그룹 완주자는 목요일부터 ELIGIBLE 이다" {
            listOf(GroupMatchingStatus.NOT_INVITED, GroupMatchingStatus.DECLINED).forEach {
                cardOf(facts(thursday, groupMatchingStatus = it)).state shouldBe SecretMatchingState.ELIGIBLE
            }
        }

        "성사된 그룹 방을 나왔거나 방이 해체된 그룹 완주자는 ELIGIBLE 이다" {
            cardOf(facts(friday, groupMatchingStatus = GroupMatchingStatus.LEFT_GROUP)) shouldBe
                SecretMatchingCard(SecretMatchingState.ELIGIBLE, firstRound, canTakeQuiz = true)
        }

        "목요일에 기다리던 그룹 완주자도 그룹 응답 마감부터 ELIGIBLE 이다" {
            val groupResponseDeadline = LocalDateTime.of(2026, 11, 20, 0, 0)
            listOf(
                GroupMatchingStatus.NO_CANDIDATE_GROUPS,
                GroupMatchingStatus.WAITING_FOR_GROUP,
            ).forEach {
                cardOf(facts(groupResponseDeadline, groupMatchingStatus = it)).state shouldBe
                    SecretMatchingState.ELIGIBLE
            }
        }

        "토 20:00 부터 ENDED 이고, 기록에만 남는 퀴즈를 풀 수 있다" {
            cardOf(facts(secondRound)) shouldBe SecretMatchingCard(SecretMatchingState.ENDED, null, canTakeQuiz = true)
            cardOf(facts(secondRound, oneToOneProgress = inProgress())).canTakeQuiz shouldBe true
        }

        "토 20:00 뒤에도 그룹 응답을 기다리는 그룹 완주자는 퀴즈를 풀 수 없어 NONE 이다" {
            cardOf(facts(secondRound, groupMatchingStatus = GroupMatchingStatus.NOT_RESPONDED)) shouldBe
                SecretMatchingCard.none()
        }
    }

    "1:1 을 늦게 완주한 회원" - {
        "금 20:00 전에 완주했으면 금 라운드까지 WAITING 이다" {
            val progress = progressCompletedAt(thursday)
            cardOf(facts(friday, oneToOneProgress = progress)) shouldBe
                SecretMatchingCard(SecretMatchingState.WAITING, firstRound)
        }

        "금 20:00 정각에 완주했으면 토 라운드를 기다린다" {
            val progress = progressCompletedAt(firstRound)
            cardOf(facts(firstRound, oneToOneProgress = progress)) shouldBe
                SecretMatchingCard(SecretMatchingState.WAITING, secondRound)
        }

        "자기 라운드가 지나고 후보가 없으면 토 20:00 전까지 AUTO_ENTERED 다" {
            val progress = progressCompletedAt(thursday)
            cardOf(facts(firstRound, oneToOneProgress = progress)) shouldBe
                SecretMatchingCard(SecretMatchingState.AUTO_ENTERED, secondRound)
        }
    }

    "1:1 을 마감 전에 완주한 회원" - {
        "목요일부터 토 20:00 전까지 AUTO_ENTERED 다" {
            val progress = progressCompletedAt(responseDeadline.minusHours(1))
            cardOf(facts(thursday, oneToOneProgress = progress)) shouldBe
                SecretMatchingCard(SecretMatchingState.AUTO_ENTERED, firstRound)
        }

        "완주 시각이 없는 진행(컬럼 전 완주·더미)도 마감 전 완주로 본다" {
            cardOf(facts(thursday, oneToOneProgress = progressCompletedWithoutTime())).state shouldBe
                SecretMatchingState.AUTO_ENTERED
        }

        "토 20:00 부터는 목요일 후보가 남아 있어도 ENDED 이고, 이미 풀었으니 퀴즈를 열지 않는다" {
            val progress = progressCompletedAt(responseDeadline.minusHours(1))
            cardOf(facts(secondRound, oneToOneProgress = progress)) shouldBe
                SecretMatchingCard(SecretMatchingState.ENDED, null, canTakeQuiz = false)
        }

        "토 20:00 뒤에 완주했으면 ENDED 이고 퀴즈를 다시 열지 않는다" {
            val progress = progressCompletedAt(secondRound.plusHours(2))
            cardOf(facts(secondRound.plusHours(3), oneToOneProgress = progress)) shouldBe
                SecretMatchingCard(SecretMatchingState.ENDED, null, canTakeQuiz = false)
        }
    }

    "시크릿 후보가 있는 회원" - {
        "토 라운드 전이면 SECRET_RESULT 와 토 라운드 시각을 준다" {
            val progress = progressCompletedAt(thursday)
            cardOf(facts(firstRound, oneToOneProgress = progress, secretCandidateOrigins = firstRoundCandidates)) shouldBe
                SecretMatchingCard(SecretMatchingState.SECRET_RESULT, secondRound)
        }

        "토 라운드 뒤에도 SECRET_RESULT 이고 남은 라운드가 없다" {
            val progress = progressCompletedAt(thursday)
            cardOf(facts(secondRound.plusHours(3), oneToOneProgress = progress, secretCandidateOrigins = firstRoundCandidates)) shouldBe
                SecretMatchingCard(SecretMatchingState.SECRET_RESULT, null)
        }
    }

    "1:1 성사 방이 끝난 회원" - {
        val onTime = progressCompletedAt(responseDeadline.minusHours(1))

        fun roomEndedAt(time: LocalDateTime) = OneToOneMatchState.RoomEnded(endedAt = time)

        "다음 라운드 전이면 AUTO_ENTERED 이고 그 라운드 시각을 준다" {
            cardOf(facts(friday, oneToOneProgress = onTime, oneToOneMatchState = roomEndedAt(thursday))) shouldBe
                SecretMatchingCard(SecretMatchingState.AUTO_ENTERED, firstRound)
            val afterFirstRound = firstRound.plusHours(1)
            cardOf(
                facts(afterFirstRound.plusHours(1), oneToOneProgress = onTime, oneToOneMatchState = roomEndedAt(afterFirstRound)),
            ) shouldBe SecretMatchingCard(SecretMatchingState.AUTO_ENTERED, secondRound)
        }

        "끝난 뒤 라운드의 시크릿 후보만 센다" {
            val afterFirstRound = firstRound.plusHours(1)
            val now = secondRound.plusHours(1)

            cardOf(
                facts(
                    now,
                    oneToOneProgress = onTime,
                    oneToOneMatchState = roomEndedAt(afterFirstRound),
                    secretCandidateOrigins = firstRoundCandidates,
                ),
            ) shouldBe SecretMatchingCard(SecretMatchingState.ENDED, null)
            cardOf(
                facts(
                    now,
                    oneToOneProgress = onTime,
                    oneToOneMatchState = roomEndedAt(afterFirstRound),
                    secretCandidateOrigins = setOf(CandidateOrigin.SECRET_FIRST, CandidateOrigin.SECRET_SECOND),
                ),
            ) shouldBe SecretMatchingCard(SecretMatchingState.SECRET_RESULT, null)
        }

        "토 20:00 뒤에 끝났으면 들어갈 라운드가 없어서 NONE 이다" {
            val afterSecondRound = secondRound.plusHours(1)
            cardOf(
                facts(afterSecondRound.plusHours(1), oneToOneProgress = onTime, oneToOneMatchState = roomEndedAt(afterSecondRound)),
            ) shouldBe SecretMatchingCard(SecretMatchingState.NONE, null)
        }
    }
})
