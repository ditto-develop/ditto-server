package com.ditto.api.review

import com.ditto.api.chat.service.ChatRoomEndService
import com.ditto.api.review.dto.ReviewAnswerSubmitRequest
import com.ditto.api.review.service.EndedChatReviewOpener
import com.ditto.api.review.service.MemberReviewService
import com.ditto.api.support.IntegrationTest
import com.ditto.api.system.featureflag.FeatureFlags
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.chat.ChatMessageFixture
import com.ditto.domain.chat.ChatRoomFixture
import com.ditto.domain.chat.entity.ChatRoom
import com.ditto.domain.chat.entity.ChatRoomMember
import com.ditto.domain.chat.repository.ChatMessageRepository
import com.ditto.domain.chat.repository.ChatRoomMemberRepository
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.match.GroupMatchFixture
import com.ditto.domain.match.PersonalMatchFixture
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.repository.GroupMatchRepository
import com.ditto.domain.match.repository.PersonalMatchRepository
import com.ditto.domain.quiz.QuizSetFixture
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.review.entity.ChatEndType
import com.ditto.domain.review.entity.ExitReason
import com.ditto.domain.review.entity.MeetingStatus
import com.ditto.domain.review.entity.MemberReview
import com.ditto.domain.review.entity.ReviewProgressStatus
import com.ditto.domain.review.repository.MemberReviewRepository
import com.ditto.domain.review.repository.ReviewAnswerRepository
import com.ditto.domain.system.entity.FeatureFlag
import com.ditto.domain.system.entity.FeatureFlagKey
import com.ditto.domain.system.repository.FeatureFlagRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import javax.sql.DataSource

private val FRIDAY = LocalDateTime.of(2026, 3, 13, 12, 0)
private val AFTER_EXPIRY = LocalDateTime.of(2026, 3, 16, 0, 0)
private const val LEAVER = 1L
private const val STAYER = 2L

/** 1:1 종료 유형별 평가 문항(1월 실험 B). 방 종료부터 제출까지 이어서 본다. */
class ChatEndReviewTest(
    private val endedChatReviewOpener: EndedChatReviewOpener,
    private val chatRoomEndService: ChatRoomEndService,
    private val memberReviewService: MemberReviewService,
    private val memberReviewRepository: MemberReviewRepository,
    private val reviewAnswerRepository: ReviewAnswerRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val chatRoomMemberRepository: ChatRoomMemberRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val personalMatchRepository: PersonalMatchRepository,
    private val groupMatchRepository: GroupMatchRepository,
    private val quizSetRepository: QuizSetRepository,
    private val featureFlagRepository: FeatureFlagRepository,
    private val featureFlags: FeatureFlags,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    // 플래그는 1분 캐시라 비우지 않으면 다른 테스트로 새어 나간다.
    beforeTest { featureFlags.evict() }
    afterTest { featureFlags.evict() }

    fun startExperiment() {
        featureFlagRepository.save(FeatureFlag.of(FeatureFlagKey.CHAT_END_REVIEW).apply { enable(FRIDAY, 1L) })
        featureFlags.evict()
    }

    fun stopExperiment() {
        featureFlagRepository.deleteAll()
        featureFlags.evict()
    }

    fun savePersonalRoom(): ChatRoom {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        val match = personalMatchRepository.save(
            PersonalMatchFixture.create(LEAVER, STAYER, quizSet.id, PersonalMatchStatus.ACCEPTED),
        )
        val room = chatRoomRepository.save(ChatRoomFixture.personal(sourceId = match.id, now = FRIDAY))
        chatRoomMemberRepository.saveAll(listOf(LEAVER, STAYER).map { ChatRoomMember.of(room.id, it) })
        return room
    }

    /** 한 사람이 나가 끝났고 평가는 아직 열리지 않은 방. */
    fun openableLeftRoom(): ChatRoom {
        val room = savePersonalRoom()
        // 나가기 전에 상대가 마지막으로 말했어도 나간 사람은 SYSTEM 메시지로만 가린다.
        chatMessageRepository.save(ChatMessageFixture.create(roomId = room.id, senderId = STAYER))
        chatRoomEndService.leave(room.id, LEAVER, FRIDAY.plusHours(1))
        return room
    }

    fun openLeftRoomReviews(): ChatRoom = openableLeftRoom().also { endedChatReviewOpener.openFor(listOf(it.id)) }

    fun openExpiredRoomReviews(): ChatRoom {
        val room = savePersonalRoom()
        chatRoomEndService.endExpired(AFTER_EXPIRY)
        endedChatReviewOpener.openFor(listOf(room.id))
        return room
    }

    fun reviewOf(room: ChatRoom, authorId: Long): MemberReview =
        memberReviewRepository.findByChatRoomIdAndAuthorMemberId(room.id, authorId).shouldNotBeNull()

    fun submit(review: MemberReview, request: ReviewAnswerSubmitRequest) = memberReviewService.submitAnswer(
        memberId = review.authorMemberId,
        reviewId = review.id,
        reviewedMemberId = if (review.authorMemberId == LEAVER) STAYER else LEAVER,
        request = request,
    )

    fun answerOf(review: MemberReview) = reviewAnswerRepository.findAllByMemberReviewIdOrderByIdAsc(review.id).single()

    val exitRequest = ReviewAnswerSubmitRequest(
        rating = 2,
        questionVersion = MemberReview.CHAT_END_QUESTION_VERSION,
        exitReason = ExitReason.NO_REPLY,
    )

    "종료 유형 기록" - {
        "같은 방이라도 나간 사람과 남은 사람의 종료 유형이 다르다" {
            startExperiment()
            val room = openLeftRoomReviews()

            reviewOf(room, LEAVER).endType shouldBe ChatEndType.SELF_LEFT
            reviewOf(room, STAYER).endType shouldBe ChatEndType.PARTNER_LEFT
        }

        "시간이 다 돼 끝나면 두 사람 모두 시간 만료다" {
            startExperiment()
            val room = openExpiredRoomReviews()

            listOf(LEAVER, STAYER).map { reviewOf(room, it).endType }.toSet() shouldBe setOf(ChatEndType.EXPIRED)
        }

        "사용자가 끝냈는데 나간 기록이 없으면 확인 불가다" {
            startExperiment()
            val room = savePersonalRoom()
            chatRoomRepository.save(room.apply { endByUser(FRIDAY.plusHours(1)) })
            endedChatReviewOpener.openFor(listOf(room.id))

            reviewOf(room, LEAVER).endType shouldBe ChatEndType.UNKNOWN
        }

        "본문을 풀 수 없는 메시지가 있는 방도 나간 사람을 알고, 함께 연 다른 방의 평가를 막지 않는다" {
            startExperiment()
            val broken = openableLeftRoom()
            val healthy = openableLeftRoom()
            JdbcTemplate(dataSource).update("update chat_message set content = 'enc:v1:broken' where room_id = ?", broken.id)

            endedChatReviewOpener.openMissing()

            reviewOf(healthy, LEAVER).endType shouldBe ChatEndType.SELF_LEFT
            reviewOf(broken, LEAVER).endType shouldBe ChatEndType.SELF_LEFT
        }

        "그룹 평가에는 종료 유형도 새 문항도 없다" {
            startExperiment()
            val quizSet = quizSetRepository.save(QuizSetFixture.create())
            val match = groupMatchRepository.save(GroupMatchFixture.create(quizSetId = quizSet.id, acceptedCount = 3))
            val room = chatRoomRepository.save(ChatRoomFixture.group(sourceId = match.id, now = FRIDAY))
            chatRoomMemberRepository.saveAll(listOf(LEAVER, STAYER, 3L).map { ChatRoomMember.of(room.id, it) })
            chatRoomEndService.endExpired(AFTER_EXPIRY)
            endedChatReviewOpener.openFor(listOf(room.id))

            val review = reviewOf(room, LEAVER)
            review.endType shouldBe null
            review.questionVersion shouldBe null
        }
    }

    "실험 시작과 중단" - {
        "켜기 전에 열린 평가는 종료 유형만 남고, 켠 뒤에도 기존 문항이다" {
            val room = openLeftRoomReviews()
            startExperiment()

            val response = memberReviewService.getMyPendingReviews(LEAVER).single()
            response.chatRoomId shouldBe room.id
            response.questionVersion shouldBe null
            response.endType shouldBe ChatEndType.SELF_LEFT
        }

        "켠 뒤에 열린 평가는 꺼도 새 문항으로 남고 낼 수 있다" {
            startExperiment()
            val room = openLeftRoomReviews()
            stopExperiment()

            memberReviewService.getMyPendingReviews(LEAVER).single().questionVersion shouldBe
                MemberReview.CHAT_END_QUESTION_VERSION
            submit(reviewOf(room, LEAVER), exitRequest).status shouldBe ReviewProgressStatus.COMPLETED
        }
    }

    "제출" - {
        "나간 이유를 저장하고 만남 상태는 비워 둔다" {
            startExperiment()
            val review = reviewOf(openLeftRoomReviews(), LEAVER)

            submit(review, exitRequest)

            val answer = answerOf(review)
            answer.exitReason shouldBe ExitReason.NO_REPLY
            answer.meetingStatus shouldBe null
            answer.questionVersion shouldBe MemberReview.CHAT_END_QUESTION_VERSION
        }

        "같은 나간 이유를 다시 보내면 성공하고, 이유만 바꾸면 거부한다" {
            startExperiment()
            val review = reviewOf(openLeftRoomReviews(), LEAVER)
            submit(review, exitRequest)

            submit(review, exitRequest).status shouldBe ReviewProgressStatus.COMPLETED
            shouldThrow<WarnException> { submit(review, exitRequest.copy(exitReason = ExitReason.OTHER)) }
                .errorCode shouldBe ErrorCode.REVIEW_ANSWER_NOT_MODIFIABLE
        }

        "더 이어가고 싶지 않았다는 답(false)도 저장한다" {
            startExperiment()
            val review = reviewOf(openExpiredRoomReviews(), STAYER)

            submit(
                review,
                ReviewAnswerSubmitRequest(
                    meetingStatus = MeetingStatus.CHAT_ONLY,
                    rating = 3,
                    questionVersion = MemberReview.CHAT_END_QUESTION_VERSION,
                    wantsToContinue = false,
                ),
            )

            answerOf(review).wantsToContinue shouldBe false
        }

        "옛 앱이 만남 상태만 보내도 받고, 새 문항의 응답으로 남기지 않는다" {
            startExperiment()
            val review = reviewOf(openLeftRoomReviews(), LEAVER)

            submit(review, ReviewAnswerSubmitRequest(meetingStatus = MeetingStatus.NO_REPLY, rating = 1))

            val answer = answerOf(review)
            answer.meetingStatus shouldBe MeetingStatus.NO_REPLY
            answer.questionVersion shouldBe null
            answer.exitReason shouldBe null
        }

        "문항과 맞지 않는 답은 거부하고 아무것도 남기지 않는다" {
            startExperiment()
            val review = reviewOf(openLeftRoomReviews(), STAYER)

            shouldThrow<WarnException> { submit(review, exitRequest) }.errorCode shouldBe ErrorCode.INVALID_REVIEW_ANSWER

            answerOf(review).isAnswered shouldBe false
        }
    }
})
