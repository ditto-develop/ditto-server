package com.ditto.api.match

import com.ditto.api.match.service.MatchmakingService
import com.ditto.api.support.IntegrationTest
import com.ditto.api.system.featureflag.FeatureFlagAdminService
import com.ditto.api.system.featureflag.FeatureFlags
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.chat.ChatRoomFixture
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.match.MatchCandidateFixture
import com.ditto.domain.match.PersonalMatchFixture
import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.entity.InvitationStatus
import com.ditto.domain.match.repository.GroupMatchMemberRepository
import com.ditto.domain.match.repository.GroupMatchRepository
import com.ditto.domain.match.repository.MatchCandidateRepository
import com.ditto.domain.match.repository.PersonalMatchRepository
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.Gender
import com.ditto.domain.member.entity.GenderPreference
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.entity.MemberBlock
import com.ditto.domain.member.repository.MemberBlockRepository
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quiz.QuizAnswerFixture
import com.ditto.domain.quiz.QuizFixture
import com.ditto.domain.quiz.QuizProgressFixture
import com.ditto.domain.quiz.QuizSetFixture
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.system.entity.FeatureFlagKey
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.time.LocalDate
import java.time.LocalDateTime
import javax.sql.DataSource

class MatchmakingServiceTest(
    private val matchmakingService: MatchmakingService,
    private val memberRepository: MemberRepository,
    private val quizSetRepository: QuizSetRepository,
    private val quizRepository: QuizRepository,
    private val quizAnswerRepository: QuizAnswerRepository,
    private val quizProgressRepository: QuizProgressRepository,
    private val personalMatchRepository: PersonalMatchRepository,
    private val matchCandidateRepository: MatchCandidateRepository,
    private val groupMatchRepository: GroupMatchRepository,
    private val groupMatchMemberRepository: GroupMatchMemberRepository,
    private val memberBlockRepository: MemberBlockRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val featureFlags: FeatureFlags,
    private val featureFlagAdminService: FeatureFlagAdminService,
    dataSource: DataSource,
) : IntegrationTest(
    dataSource,
    {
        beforeTest { featureFlags.evict() }
        afterTest { featureFlags.evict() }

        // 성별·나이 미상 회원은 매칭에서 제외되므로, 성별/나이 무관 점수 테스트의 기본 회원은 둘 다 갖게 둔다.
        fun saveMember(
            nickname: String,
            status: MemberStatus = MemberStatus.ACTIVE,
            gender: Gender? = Gender.MALE,
            age: Int? = 25,
        ): Long =
            memberRepository.save(
                MemberFixture.create(nickname = nickname, status = status, gender = gender, age = age),
            ).id

        fun saveOneToOneQuizSetWithTwoQuizzes(): Triple<Long, Long, Long> {
            val quizSetId = quizSetRepository.save(QuizSetFixture.create(matchingType = MatchingType.ONE_TO_ONE)).id
            val quizId1 = quizRepository.save(QuizFixture.create(quizSetId = quizSetId, displayOrder = 1)).id
            val quizId2 = quizRepository.save(QuizFixture.create(quizSetId = quizSetId, displayOrder = 2)).id
            return Triple(quizSetId, quizId1, quizId2)
        }

        fun saveAnswers(memberId: Long, vararg quizIdToChoice: Pair<Long, Long>) {
            quizIdToChoice.forEach { (quizId, choiceId) ->
                quizAnswerRepository.save(
                    QuizAnswerFixture.create(
                        memberId = memberId,
                        quizId = quizId,
                        choiceId = choiceId,
                    ),
                )
            }
        }

        fun saveCompletedProgress(
            memberId: Long,
            quizSetId: Long,
            total: Int,
            preferredGender: GenderPreference = GenderPreference.ANY,
            completedAt: LocalDateTime? = null,
        ) {
            val progress = QuizProgressFixture.create(memberId = memberId, quizSetId = quizSetId, totalCount = total)
            repeat(total) { progress.recordAnswer(completedAt) } // COMPLETED 로 만든다
            progress.selectPreferredGender(preferredGender)
            quizProgressRepository.save(progress)
        }

        "generateCandidates" - {

            "완료자들의 페어를 계산해 양방향 후보로 저장한다" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val a = saveMember("회원A")
                val b = saveMember("회원B")
                val c = saveMember("회원C")
                // A·B 두 문항 모두 일치(100점), C 는 두 번째 문항이 달라 A·B 와 각각 50점
                saveAnswers(a, quizId1 to 1L, quizId2 to 1L)
                saveAnswers(b, quizId1 to 1L, quizId2 to 1L)
                saveAnswers(c, quizId1 to 1L, quizId2 to 2L)
                listOf(a, b, c).forEach { saveCompletedProgress(it, quizSetId, total = 2) }

                val summary = matchmakingService.generateMatchingCandidates(quizSetId)

                // 처음 만드는 거라 지운 행은 없고 페어마다 2행씩 저장한다.
                summary.participantCount shouldBe 3
                summary.matches.map { it.memberIds } shouldContainExactlyInAnyOrder
                    listOf(setOf(a, b), setOf(a, c), setOf(b, c))
                summary.rowCounts.deletedCount shouldBe 0
                summary.rowCounts.savedCount shouldBe 6

                // 점수가 낮은 C도 후보를 받는다.
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(c, quizSetId)
                    .map { it.otherMemberId } shouldContainExactlyInAnyOrder listOf(a, b)

                // 일치 문항 수도 같이 저장된다. A와 B는 두 문항 모두 같다.
                val abCandidate = matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(a, quizSetId)
                    .first { it.otherMemberId == b }
                abCandidate.matchedQuestionCount shouldBe 2
                abCandidate.totalQuestionCount shouldBe 2
            }

            "마감 뒤 완주자는 풀에서 빠지고 마감 시각 완주자와 완주 시각 미기록자는 남는다" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val endDate = quizSetRepository.findById(quizSetId).get().endDate
                val onTime = saveMember("정시완주")
                val withoutCompletedAt = saveMember("시각미기록")
                val late = saveMember("늦은완주")
                listOf(onTime, withoutCompletedAt, late).forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                saveCompletedProgress(onTime, quizSetId, total = 2, completedAt = endDate)
                saveCompletedProgress(withoutCompletedAt, quizSetId, total = 2)
                saveCompletedProgress(late, quizSetId, total = 2, completedAt = endDate.plusSeconds(1))

                val summary = matchmakingService.generateMatchingCandidates(quizSetId)

                summary.participantCount shouldBe 2
                summary.matches.map { it.memberIds } shouldContainExactlyInAnyOrder listOf(setOf(onTime, withoutCompletedAt))
                matchmakingService.matchingPoolMemberIds(quizSetId) shouldBe setOf(onTime, withoutCompletedAt)
            }

            "차단 관계인 두 사람은 후보 페어가 되지 않는다" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val a = saveMember("차단회원A")
                val b = saveMember("차단회원B")
                // 두 문항 모두 일치해 원래라면 반드시 페어가 되는 조합이다.
                saveAnswers(a, quizId1 to 1L, quizId2 to 1L)
                saveAnswers(b, quizId1 to 1L, quizId2 to 1L)
                listOf(a, b).forEach { saveCompletedProgress(it, quizSetId, total = 2) }
                memberBlockRepository.save(MemberBlock.create(blockerId = a, blockedMemberId = b))

                matchmakingService.generateMatchingCandidates(quizSetId)

                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(a, quizSetId) shouldHaveSize 0
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(b, quizSetId) shouldHaveSize 0
            }

            "차단이 없으면 같은 조합이 후보가 된다 (위 케이스의 대조군)" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val a = saveMember("정상회원A")
                val b = saveMember("정상회원B")
                saveAnswers(a, quizId1 to 1L, quizId2 to 1L)
                saveAnswers(b, quizId1 to 1L, quizId2 to 1L)
                listOf(a, b).forEach { saveCompletedProgress(it, quizSetId, total = 2) }

                matchmakingService.generateMatchingCandidates(quizSetId)

                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(a, quizSetId)
                    .map { it.otherMemberId } shouldBe listOf(b)
            }

            "완료한 참여자가 없으면 후보를 만들지 않는다" {
                val (quizSetId, _, _) = saveOneToOneQuizSetWithTwoQuizzes()
                val a = saveMember("회원A")
                // 답변/완료 처리 없음 → 완료자 0명

                matchmakingService.generateMatchingCandidates(quizSetId)

                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(a, quizSetId) shouldHaveSize 0
            }

            "이미 ACCEPTED 매칭된 회원은 제외된다" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val a = saveMember("회원A")
                val b = saveMember("회원B")
                val c = saveMember("회원C")
                listOf(a, b, c).forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                listOf(a, b, c).forEach { saveCompletedProgress(it, quizSetId, total = 2) }
                // A-B 가 이미 성사 → A,B 제외 → 남는 후보 풀은 C 1명뿐 → 후보 없음
                personalMatchRepository.save(
                    PersonalMatchFixture.create(
                        requesterId = a,
                        receiverId = b,
                        quizSetId = quizSetId,
                        status = PersonalMatchStatus.ACCEPTED,
                    ),
                )

                matchmakingService.generateMatchingCandidates(quizSetId)

                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(a, quizSetId) shouldHaveSize 0
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(b, quizSetId) shouldHaveSize 0
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(c, quizSetId) shouldHaveSize 0
            }

            "성별 선호가 맞지 않는 페어는 후보에서 제외된다 (상호호환 하드 필터)" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val maleA = saveMember("남A", gender = Gender.MALE)
                val femaleB = saveMember("여B", gender = Gender.FEMALE)
                val maleC = saveMember("남C", gender = Gender.MALE)
                // 모두 두 문항 일치(100점). 전부 이성 선호 → 남-남(A-C)은 비호환.
                listOf(maleA, femaleB, maleC).forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                listOf(maleA, femaleB, maleC).forEach {
                    saveCompletedProgress(it, quizSetId, total = 2, preferredGender = GenderPreference.OPPOSITE)
                }

                matchmakingService.generateMatchingCandidates(quizSetId)

                // A-B, B-C 만 상호호환 → 저장. A-C(남-남)는 제외.
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(maleA, quizSetId)
                    .map { it.otherMemberId } shouldBe listOf(femaleB)
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(maleC, quizSetId)
                    .map { it.otherMemberId } shouldBe listOf(femaleB)
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(femaleB, quizSetId)
                    .map { it.otherMemberId }.toSet() shouldBe setOf(maleA, maleC)
            }

            "성별 미상(null) 회원은 매칭에서 제외된다 (성별 필수)" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val male = saveMember("남A", gender = Gender.MALE)
                val female = saveMember("여B", gender = Gender.FEMALE)
                val unknown = saveMember("성별미상", gender = null)
                listOf(male, female, unknown).forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                listOf(male, female, unknown).forEach {
                    saveCompletedProgress(it, quizSetId, total = 2, preferredGender = GenderPreference.OPPOSITE)
                }

                matchmakingService.generateMatchingCandidates(quizSetId)

                // 남-여만 매칭, 성별 미상 회원은 후보 풀에서 제외되어 어디에도 노출되지 않음
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(male, quizSetId)
                    .map { it.otherMemberId } shouldBe listOf(female)
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(female, quizSetId)
                    .map { it.otherMemberId } shouldBe listOf(male)
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(unknown, quizSetId) shouldHaveSize 0
            }

            "나이차가 10을 넘는 페어는 후보에서 제외된다" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val young = saveMember("남20", gender = Gender.MALE, age = 20)
                val old = saveMember("여35", gender = Gender.FEMALE, age = 35) // 나이차 15
                listOf(young, old).forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                listOf(young, old).forEach {
                    saveCompletedProgress(it, quizSetId, total = 2, preferredGender = GenderPreference.OPPOSITE)
                }

                matchmakingService.generateMatchingCandidates(quizSetId)

                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(young, quizSetId) shouldHaveSize 0
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(old, quizSetId) shouldHaveSize 0
            }

            "나이 미상(null) 회원은 매칭에서 제외된다 (나이 필수)" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val male = saveMember("남A", gender = Gender.MALE, age = 25)
                val female = saveMember("여B", gender = Gender.FEMALE, age = 25)
                val ageUnknown = saveMember("나이미상", gender = Gender.FEMALE, age = null)
                listOf(male, female, ageUnknown).forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                listOf(male, female, ageUnknown).forEach {
                    saveCompletedProgress(it, quizSetId, total = 2, preferredGender = GenderPreference.OPPOSITE)
                }

                matchmakingService.generateMatchingCandidates(quizSetId)

                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(male, quizSetId)
                    .map { it.otherMemberId } shouldBe listOf(female)
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(ageUnknown, quizSetId) shouldHaveSize 0
            }

            "ACTIVE 가 아닌(PENDING) 회원은 제외된다" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val a = saveMember("회원A")
                val b = saveMember("회원B")
                val pending = saveMember("대기회원", MemberStatus.PENDING)
                listOf(a, b, pending).forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                listOf(a, b, pending).forEach { saveCompletedProgress(it, quizSetId, total = 2) }

                matchmakingService.generateMatchingCandidates(quizSetId)

                // pending 제외 → A-B 만 후보, pending 은 어디에도 노출되지 않음
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(a, quizSetId)
                    .map { it.otherMemberId } shouldBe listOf(b)
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(b, quizSetId)
                    .map { it.otherMemberId } shouldBe listOf(a)
                matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(pending, quizSetId) shouldHaveSize 0
            }
        }

        "loadMatchingPoolParticipants" - {
            "완료자에서 제외 정책에 걸린 회원을 빼고 답변·성별·선호를 함께 담는다" {
                val (quizSetId, quizId1, quizId2) = saveOneToOneQuizSetWithTwoQuizzes()
                val active = saveMember("활성", gender = Gender.FEMALE, age = 27)
                val suspended = saveMember("정지", status = MemberStatus.SUSPENDED)
                val notCompleted = saveMember("미완주")
                saveAnswers(active, quizId1 to 1L, quizId2 to 2L)
                saveCompletedProgress(active, quizSetId, total = 2, preferredGender = GenderPreference.OPPOSITE)
                saveCompletedProgress(suspended, quizSetId, total = 2)
                quizProgressRepository.save(QuizProgressFixture.create(memberId = notCompleted, quizSetId = quizSetId, totalCount = 2))

                val participants = matchmakingService.loadMatchingPoolParticipants(quizSetId)

                participants.map { it.memberId } shouldBe listOf(active)
                val participant = participants.single()
                participant.answers shouldBe mapOf(quizId1 to 1L, quizId2 to 2L)
                participant.gender shouldBe Gender.FEMALE
                participant.age shouldBe 27
                participant.preferredGender shouldBe GenderPreference.OPPOSITE
            }

            "퀴즈셋이 없으면 빈 목록이다" {
                matchmakingService.loadMatchingPoolParticipants(99999L) shouldBe emptyList()
            }
        }

        "generateCandidates — 그룹" - {

            fun saveGroupQuizSetWithTwoQuizzes(): Triple<Long, Long, Long> {
                val quizSetId = quizSetRepository.save(QuizSetFixture.create(matchingType = MatchingType.GROUP)).id
                val quizId1 = quizRepository.save(QuizFixture.create(quizSetId = quizSetId, displayOrder = 1)).id
                val quizId2 = quizRepository.save(QuizFixture.create(quizSetId = quizSetId, displayOrder = 2)).id
                return Triple(quizSetId, quizId1, quizId2)
            }

            "완료자들을 후보 그룹으로 저장한다" {
                val (quizSetId, quizId1, quizId2) = saveGroupQuizSetWithTwoQuizzes()
                val members = listOf("그룹회원A", "그룹회원B", "그룹회원C").map { saveMember(it) }
                // 셋 다 같은 답 → 모든 페어 100점 → 그룹 점수도 100점
                members.forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                members.forEach { saveCompletedProgress(it, quizSetId, total = 2) }

                val summary = matchmakingService.generateMatchingCandidates(quizSetId)

                // 방 1행 + 멤버 3행 저장
                summary.rowCounts.deletedCount shouldBe 0
                summary.rowCounts.savedCount shouldBe 4
                summary.matches.map { it.memberIds } shouldBe listOf(members.toSet())

                // 3명이면 ⌈3 / 6⌉ = 1이라 그룹은 하나뿐이다
                val rooms = groupMatchRepository.findByQuizSetId(quizSetId)
                rooms shouldHaveSize 1
                rooms.first().score shouldBe 100.0
                rooms.first().isActive shouldBe false
                rooms.first().acceptedCount shouldBe 0

                val roomMembers = groupMatchMemberRepository.findByRoomId(rooms.first().id)
                roomMembers.map { it.memberId }.sorted() shouldBe members.sorted()
                roomMembers.forEach { it.status shouldBe InvitationStatus.PENDING }
            }

            "그룹 퀴즈셋은 페어 후보(match_candidate)를 남기지 않는다" {
                val (quizSetId, quizId1, quizId2) = saveGroupQuizSetWithTwoQuizzes()
                val members = listOf("페어없음A", "페어없음B", "페어없음C").map { saveMember(it) }
                members.forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                members.forEach { saveCompletedProgress(it, quizSetId, total = 2) }

                matchmakingService.generateMatchingCandidates(quizSetId)

                members.forEach {
                    matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(it, quizSetId) shouldHaveSize 0
                }
            }

            "성별·나이 미상 회원도 후보 그룹에 들어간다" {
                // 1:1은 성별 상호 선호와 나이차를 따져 제외하지만, 그룹은 두 조건을 쓰지 않는다.
                val (quizSetId, quizId1, quizId2) = saveGroupQuizSetWithTwoQuizzes()
                val known = saveMember("성별있음A")
                val genderUnknown = saveMember("그룹성별미상", gender = null)
                val ageUnknown = saveMember("그룹나이미상", age = null)
                val members = listOf(known, genderUnknown, ageUnknown)
                members.forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                members.forEach { saveCompletedProgress(it, quizSetId, total = 2) }

                matchmakingService.generateMatchingCandidates(quizSetId)

                val rooms = groupMatchRepository.findByQuizSetId(quizSetId)
                rooms shouldHaveSize 1
                groupMatchMemberRepository.findByRoomId(rooms.first().id)
                    .map { it.memberId }.sorted() shouldBe members.sorted()
            }

            "아무도 응답하지 않았으면 재생성이 기존 방·멤버를 지우고 다시 깐다" {
                val (quizSetId, quizId1, quizId2) = saveGroupQuizSetWithTwoQuizzes()
                val members = listOf("무응답A", "무응답B", "무응답C").map { saveMember(it) }
                members.forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                members.forEach { saveCompletedProgress(it, quizSetId, total = 2) }
                matchmakingService.generateMatchingCandidates(quizSetId)
                val firstRoomIds = groupMatchRepository.findByQuizSetId(quizSetId).map { it.id }

                val summary = matchmakingService.generateMatchingCandidates(quizSetId)

                summary.rowCounts.deletedCount shouldBe 4
                summary.rowCounts.savedCount shouldBe 4
                val regeneratedRoomIds = groupMatchRepository.findByQuizSetId(quizSetId).map { it.id }
                firstRoomIds shouldHaveSize 1
                regeneratedRoomIds shouldHaveSize 1
                regeneratedRoomIds shouldNotBe firstRoomIds
            }

            "이미 응답이 시작된 퀴즈셋은 거부하고 기존 후보를 건드리지 않는다" {
                val (quizSetId, quizId1, quizId2) = saveGroupQuizSetWithTwoQuizzes()
                val members = listOf("재생성A", "재생성B", "재생성C").map { saveMember(it) }
                members.forEach { saveAnswers(it, quizId1 to 1L, quizId2 to 1L) }
                members.forEach { saveCompletedProgress(it, quizSetId, total = 2) }
                matchmakingService.generateMatchingCandidates(quizSetId)

                // 수락이 임계값에 닿아 방이 활성화된 상태를 만든다 (채팅방이 이 방 ID를 가리키게 된다)
                val activatedRoom = groupMatchRepository.findByQuizSetId(quizSetId).first()
                repeat(3) { activatedRoom.recordAcceptance() }
                groupMatchRepository.save(activatedRoom)

                // 조용히 건너뛰면 어드민에게 성공처럼 보이므로 예외로 알린다
                val exception = shouldThrow<WarnException> { matchmakingService.generateMatchingCandidates(quizSetId) }
                exception.errorCode shouldBe ErrorCode.MATCH_CANDIDATES_ALREADY_RESPONDED

                // 지워지지 않고 그대로 남아야 한다 — 지우면 열린 채팅방이 고아가 된다
                val rooms = groupMatchRepository.findByQuizSetId(quizSetId)
                rooms shouldHaveSize 1
                rooms.first().id shouldBe activatedRoom.id
                rooms.first().isActive shouldBe true
            }
        }

        "generateSecretRoundCandidates" - {
            // 2026-11-16(월) 시작 주. 1차 라운드 금 20:00, 2차 라운드 토 20:00.
            val monday = LocalDate.of(2026, 11, 16)
            val firstRoundStartsAt = monday.plusDays(4).atTime(20, 0)

            fun saveWeekQuizSetWithTwoQuizzes(): Triple<Long, Long, Long> {
                val quizSetId = quizSetRepository.save(
                    QuizSetFixture.create(
                        startDate = monday.atStartOfDay(),
                        endDate = monday.plusDays(2).atTime(23, 59, 59),
                        matchingType = MatchingType.ONE_TO_ONE,
                    ),
                ).id
                val quizId1 = quizRepository.save(QuizFixture.create(quizSetId = quizSetId, displayOrder = 1)).id
                val quizId2 = quizRepository.save(QuizFixture.create(quizSetId = quizSetId, displayOrder = 2)).id
                return Triple(quizSetId, quizId1, quizId2)
            }

            fun saveCompleted(quizSetId: Long, quizId1: Long, quizId2: Long, memberId: Long, completedAt: LocalDateTime? = null) {
                saveAnswers(memberId, quizId1 to 1L, quizId2 to 1L)
                saveCompletedProgress(memberId, quizSetId, total = 2, completedAt = completedAt)
            }

            fun candidatePairsOf(quizSetId: Long, origin: CandidateOrigin): List<Set<Long>> =
                matchCandidateRepository.findAll()
                    .filter { it.quizSetId == quizSetId && it.candidateOrigin == origin }
                    .map { setOf(it.ownerMemberId, it.otherMemberId) }
                    .distinct()

            "1차 라운드는 기존 후보를 남기고 아직 후보가 아닌 쌍만 출처를 붙여 더한다" {
                val (quizSetId, quizId1, quizId2) = saveWeekQuizSetWithTwoQuizzes()
                val a = saveMember("시크릿A")
                val b = saveMember("시크릿B")
                val c = saveMember("시크릿C")
                listOf(a, b, c).forEach { saveCompleted(quizSetId, quizId1, quizId2, it) }
                matchCandidateRepository.saveAll(
                    listOf(
                        MatchCandidateFixture.create(ownerMemberId = a, otherMemberId = b, quizSetId = quizSetId),
                        MatchCandidateFixture.create(ownerMemberId = b, otherMemberId = a, quizSetId = quizSetId),
                    ),
                )

                val result = matchmakingService.generateSecretRoundCandidates(quizSetId, CandidateOrigin.SECRET_FIRST)

                result.alreadyGenerated shouldBe false
                result.poolSize shouldBe 3
                result.savedCount shouldBe 4
                result.newCandidateOwnerIds shouldBe setOf(a, b, c)
                candidatePairsOf(quizSetId, CandidateOrigin.REGULAR) shouldContainExactlyInAnyOrder listOf(setOf(a, b))
                candidatePairsOf(quizSetId, CandidateOrigin.SECRET_FIRST) shouldContainExactlyInAnyOrder
                    listOf(setOf(a, c), setOf(b, c))
            }

            "라운드 시각 전에 늦게 완주한 회원은 들고, 라운드 시각부터 완주한 회원은 빠진다" {
                val (quizSetId, quizId1, quizId2) = saveWeekQuizSetWithTwoQuizzes()
                val thursdayFinisher = saveMember("목요일완주")
                val beforeRoundFinisher = saveMember("금요일1959완주")
                val atRoundFinisher = saveMember("금요일2000완주")
                saveCompleted(quizSetId, quizId1, quizId2, thursdayFinisher, monday.plusDays(3).atTime(10, 0))
                saveCompleted(quizSetId, quizId1, quizId2, beforeRoundFinisher, firstRoundStartsAt.minusSeconds(1))
                saveCompleted(quizSetId, quizId1, quizId2, atRoundFinisher, firstRoundStartsAt)

                val result = matchmakingService.generateSecretRoundCandidates(quizSetId, CandidateOrigin.SECRET_FIRST)

                result.poolSize shouldBe 2
                candidatePairsOf(quizSetId, CandidateOrigin.SECRET_FIRST) shouldContainExactlyInAnyOrder
                    listOf(setOf(thursdayFinisher, beforeRoundFinisher))
            }

            "1:1 성사자는 빠지고, 거절 쌍은 다시 짝짓지 않으며, 대기 신청 쌍은 다시 짝지을 수 있다" {
                val (quizSetId, quizId1, quizId2) = saveWeekQuizSetWithTwoQuizzes()
                val matchedA = saveMember("성사A")
                val matchedB = saveMember("성사B")
                val rejecter = saveMember("거절한사람")
                val rejected = saveMember("거절당한사람")
                val pendingReceiver = saveMember("대기받은사람")
                listOf(matchedA, matchedB, rejecter, rejected, pendingReceiver)
                    .forEach { saveCompleted(quizSetId, quizId1, quizId2, it) }
                personalMatchRepository.saveAll(
                    listOf(
                        PersonalMatchFixture.create(matchedA, matchedB, quizSetId, PersonalMatchStatus.ACCEPTED),
                        PersonalMatchFixture.create(rejected, rejecter, quizSetId, PersonalMatchStatus.REJECTED),
                        PersonalMatchFixture.create(rejecter, pendingReceiver, quizSetId, PersonalMatchStatus.PENDING),
                    ),
                )

                val result = matchmakingService.generateSecretRoundCandidates(quizSetId, CandidateOrigin.SECRET_FIRST)

                result.poolSize shouldBe 3
                candidatePairsOf(quizSetId, CandidateOrigin.SECRET_FIRST) shouldContainExactlyInAnyOrder
                    listOf(setOf(rejecter, pendingReceiver), setOf(rejected, pendingReceiver))
            }

            "라운드 전에 성사 방이 끝났으면 다시 들고, 라운드 시각부터 끝났거나 방에 남아 있으면 빠진다" {
                featureFlagAdminService.set(FeatureFlagKey.SECRET_MATCHING, enabled = true, adminMemberId = 1L)
                val (quizSetId, quizId1, quizId2) = saveWeekQuizSetWithTwoQuizzes()
                val thursday = monday.plusDays(3).atTime(10, 0)
                val leftBeforeRound = saveMember("라운드전나감")
                val leftBeforeRoundPartner = saveMember("라운드전나감상대")
                val leftAtRound = saveMember("라운드정각나감")
                val leftAtRoundPartner = saveMember("라운드정각나감상대")
                val stillInRoom = saveMember("대화중")
                val stillInRoomPartner = saveMember("대화중상대")
                val unmatched = saveMember("미성사")
                listOf(
                    leftBeforeRound, leftBeforeRoundPartner, leftAtRound, leftAtRoundPartner,
                    stillInRoom, stillInRoomPartner, unmatched,
                ).forEach { saveCompleted(quizSetId, quizId1, quizId2, it) }
                fun saveAcceptedMatchWithRoom(memberId: Long, partnerId: Long, endedAt: LocalDateTime?) {
                    matchCandidateRepository.saveAll(
                        listOf(
                            MatchCandidateFixture.create(ownerMemberId = memberId, otherMemberId = partnerId, quizSetId = quizSetId),
                            MatchCandidateFixture.create(ownerMemberId = partnerId, otherMemberId = memberId, quizSetId = quizSetId),
                        ),
                    )
                    val match = personalMatchRepository.save(
                        PersonalMatchFixture.create(memberId, partnerId, quizSetId, PersonalMatchStatus.ACCEPTED),
                    )
                    val room = ChatRoomFixture.personal(sourceId = match.id, now = thursday)
                    endedAt?.let { room.endByUser(it) }
                    chatRoomRepository.save(room)
                }
                saveAcceptedMatchWithRoom(leftBeforeRound, leftBeforeRoundPartner, firstRoundStartsAt.minusSeconds(1))
                saveAcceptedMatchWithRoom(leftAtRound, leftAtRoundPartner, firstRoundStartsAt)
                saveAcceptedMatchWithRoom(stillInRoom, stillInRoomPartner, endedAt = null)

                val result = matchmakingService.generateSecretRoundCandidates(quizSetId, CandidateOrigin.SECRET_FIRST)

                result.poolSize shouldBe 3
                candidatePairsOf(quizSetId, CandidateOrigin.SECRET_FIRST) shouldContainExactlyInAnyOrder
                    listOf(setOf(leftBeforeRound, unmatched), setOf(leftBeforeRoundPartner, unmatched))
            }

            "시크릿 매칭 플래그가 꺼져 있으면 성사 방이 끝났어도 빠진다" {
                val (quizSetId, quizId1, quizId2) = saveWeekQuizSetWithTwoQuizzes()
                val left = saveMember("나감")
                val partner = saveMember("나감상대")
                val unmatched = saveMember("미성사")
                listOf(left, partner, unmatched).forEach { saveCompleted(quizSetId, quizId1, quizId2, it) }
                val match = personalMatchRepository.save(
                    PersonalMatchFixture.create(left, partner, quizSetId, PersonalMatchStatus.ACCEPTED),
                )
                val thursday = monday.plusDays(3).atTime(10, 0)
                chatRoomRepository.save(
                    ChatRoomFixture.personal(sourceId = match.id, now = thursday).apply { endByUser(thursday) },
                )

                val result = matchmakingService.generateSecretRoundCandidates(quizSetId, CandidateOrigin.SECRET_FIRST)

                result.poolSize shouldBe 1
            }

            "시크릿 후보가 생긴 셋은 정규 재생성을 거부하고 후보를 건드리지 않는다" {
                val (quizSetId, quizId1, quizId2) = saveWeekQuizSetWithTwoQuizzes()
                val a = saveMember("재생성거부A")
                val b = saveMember("재생성거부B")
                val c = saveMember("재생성거부C")
                listOf(a, b, c).forEach { saveCompleted(quizSetId, quizId1, quizId2, it) }
                matchCandidateRepository.saveAll(
                    listOf(
                        MatchCandidateFixture.create(ownerMemberId = a, otherMemberId = b, quizSetId = quizSetId),
                        MatchCandidateFixture.create(
                            ownerMemberId = a,
                            otherMemberId = c,
                            quizSetId = quizSetId,
                            candidateOrigin = CandidateOrigin.SECRET_FIRST,
                        ),
                    ),
                )
                val candidateCountBefore = matchCandidateRepository.countByQuizSetId(quizSetId)

                val exception = shouldThrow<WarnException> { matchmakingService.generateMatchingCandidates(quizSetId) }

                exception.errorCode shouldBe ErrorCode.MATCH_CANDIDATES_SECRET_ROUND_STARTED
                matchCandidateRepository.countByQuizSetId(quizSetId) shouldBe candidateCountBefore
            }

            "같은 라운드를 다시 돌리면 건너뛰고, 2차 라운드는 1차 후보 쌍을 다시 뽑지 않는다" {
                val (quizSetId, quizId1, quizId2) = saveWeekQuizSetWithTwoQuizzes()
                val a = saveMember("재실행A")
                val b = saveMember("재실행B")
                listOf(a, b).forEach { saveCompleted(quizSetId, quizId1, quizId2, it) }
                matchmakingService.generateSecretRoundCandidates(quizSetId, CandidateOrigin.SECRET_FIRST)

                val rerun = matchmakingService.generateSecretRoundCandidates(quizSetId, CandidateOrigin.SECRET_FIRST)
                val secondRound = matchmakingService.generateSecretRoundCandidates(quizSetId, CandidateOrigin.SECRET_SECOND)

                rerun.alreadyGenerated shouldBe true
                secondRound.alreadyGenerated shouldBe false
                secondRound.savedCount shouldBe 0
                matchCandidateRepository.countByQuizSetId(quizSetId) shouldBe 2
            }
        }
    },
)
