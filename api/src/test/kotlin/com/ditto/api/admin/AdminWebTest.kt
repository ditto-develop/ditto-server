package com.ditto.api.admin

import com.ditto.api.admin.auth.AdminPrincipal
import com.ditto.api.admin.match.OneToOneCandidateCounts
import com.ditto.api.admin.member.AdminMemberListService
import com.ditto.api.admin.notice.SystemNoticeLinkOption
import com.ditto.api.match.matching.MatchScore
import com.ditto.api.match.matching.ScoredMatch
import com.ditto.api.match.service.CandidateGenerationSummary
import com.ditto.api.match.service.CandidateRowCounts
import com.ditto.api.support.JunitDatabaseCleanExtension
import com.ditto.domain.feedback.FeedbackFixture
import com.ditto.domain.feedback.entity.FeedbackType
import com.ditto.domain.feedback.repository.FeedbackRepository
import com.ditto.domain.launchnotification.LaunchNotificationRequestFixture
import com.ditto.domain.launchnotification.entity.LaunchPlatform
import com.ditto.domain.launchnotification.repository.LaunchNotificationRequestRepository
import com.ditto.domain.match.GroupMatchFixture
import com.ditto.domain.match.PersonalMatchFixture
import com.ditto.domain.match.entity.GroupMatchMember
import com.ditto.domain.match.entity.MatchCandidate
import com.ditto.domain.match.repository.GroupMatchMemberRepository
import com.ditto.domain.match.repository.GroupMatchRepository
import com.ditto.domain.match.repository.MatchCandidateRepository
import com.ditto.domain.match.repository.PersonalMatchRepository
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.Gender
import com.ditto.domain.member.entity.Interest
import com.ditto.domain.member.entity.Job
import com.ditto.domain.member.entity.Location
import com.ditto.domain.member.entity.MemberRole
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.memberreport.MemberReportFixture
import com.ditto.domain.memberreport.entity.MemberReportSource
import com.ditto.domain.memberreport.entity.ReportedQuizComment
import com.ditto.domain.memberreport.repository.MemberReportRepository
import com.ditto.domain.notification.entity.NotificationType
import com.ditto.domain.notification.repository.NotificationRepository
import com.ditto.domain.notification.repository.SystemNoticeRepository
import com.ditto.domain.quiz.QuizAnswerFixture
import com.ditto.domain.quiz.QuizChoiceFixture
import com.ditto.domain.quiz.QuizFixture
import com.ditto.domain.quiz.QuizProgressFixture
import com.ditto.domain.quiz.QuizSetFixture
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizChoiceRepository
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.quizcomment.QuizCommentFixture
import com.ditto.domain.quizcomment.entity.QuizCommentStatus
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import com.ditto.domain.review.MemberReviewFixture
import com.ditto.domain.review.ReviewAnswerFixture
import com.ditto.domain.review.entity.ExitReason
import com.ditto.domain.review.entity.MeetingStatus
import com.ditto.domain.review.entity.MemberReview
import com.ditto.domain.review.entity.ReviewAnswerContent
import com.ditto.domain.review.repository.MemberReviewRepository
import com.ditto.domain.review.repository.ReviewAnswerRepository
import com.ditto.domain.socialaccount.entity.SocialAccount
import com.ditto.domain.socialaccount.entity.SocialProvider
import com.ditto.domain.socialaccount.repository.SocialAccountRepository
import com.ditto.infrastructure.oauth.apple.AppleNativeFakeAuthenticator
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.not
import org.hamcrest.Matchers.stringContainsInOrder
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpSession
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

// 같은 컨텍스트를 쓰는 IntegrationTest(AdminQaWebTest 등)가 커밋한 행이 남아 있을 수 있어 시작 전에 비운다.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local", "test")
@ExtendWith(JunitDatabaseCleanExtension::class)
@Transactional
class AdminWebTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var quizSetRepository: QuizSetRepository

    @Autowired
    lateinit var quizRepository: QuizRepository

    @Autowired
    lateinit var quizChoiceRepository: QuizChoiceRepository

    @Autowired
    lateinit var quizProgressRepository: QuizProgressRepository

    @Autowired
    lateinit var quizAnswerRepository: QuizAnswerRepository

    @Autowired
    lateinit var memberRepository: MemberRepository

    @Autowired
    lateinit var socialAccountRepository: SocialAccountRepository

    @Autowired
    lateinit var memberReportRepository: MemberReportRepository

    @Autowired
    lateinit var memberReviewRepository: MemberReviewRepository

    @Autowired
    lateinit var reviewAnswerRepository: ReviewAnswerRepository

    @Autowired
    lateinit var quizCommentRepository: QuizCommentRepository

    @Autowired
    lateinit var groupMatchRepository: GroupMatchRepository

    @Autowired
    lateinit var groupMatchMemberRepository: GroupMatchMemberRepository

    @Autowired
    lateinit var matchCandidateRepository: MatchCandidateRepository

    @Autowired
    lateinit var personalMatchRepository: PersonalMatchRepository

    @Autowired
    lateinit var systemNoticeRepository: SystemNoticeRepository

    @Autowired
    lateinit var notificationRepository: NotificationRepository

    @Autowired
    lateinit var feedbackRepository: FeedbackRepository

    @Autowired
    lateinit var launchNotificationRequestRepository: LaunchNotificationRequestRepository

    private fun admin(): Authentication =
        UsernamePasswordAuthenticationToken(
            AdminPrincipal(ADMIN_MEMBER_ID, "관리자", "admin@ditto.pics"),
            null,
            listOf(SimpleGrantedAuthority("ROLE_ADMIN")),
        )

    @Test
    @DisplayName("로그인 페이지는 인증 없이 열린다")
    fun loginPage() {
        mockMvc.perform(get("/admin/login")).andExpect(status().isOk)
    }

    @Test
    @DisplayName("미인증 사용자는 로그인으로 리다이렉트된다")
    fun unauthenticatedRedirects() {
        mockMvc.perform(get("/admin"))
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/login"))
    }

    @Test
    @DisplayName("대시보드는 검토 대기 신고와 24시간 지난 건수를 보여 주고, 이번 주 활성 퀴즈셋이 없으면 알린다")
    fun dashboardShowsTodos() {
        val reporter = memberRepository.save(MemberFixture.create(nickname = "대시신고자", status = MemberStatus.ACTIVE))
        val reported = memberRepository.save(MemberFixture.create(nickname = "대시피신고자", status = MemberStatus.ACTIVE))
        memberReportRepository.save(MemberReportFixture.create(reporterId = reporter.id, reportedMemberId = reported.id))

        mockMvc.perform(get("/admin").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(stringContainsInOrder("검토 대기 신고", "1건", "24시간 지난 건 없음")))
            .andExpect(content().string(containsString("이번 주 활성 퀴즈셋이 없습니다.")))

        // 서버 시각을 하루 넘게 옮기면 같은 신고가 24시간 지난 건으로 잡힌다.
        val dayLater = LocalDateTime.now().plusHours(25).withSecond(0).withNano(0).toString()
        mockMvc.perform(post("/admin/time-override").with(authentication(admin())).with(csrf()).param("dateTime", dayLater))
        mockMvc.perform(get("/admin").with(authentication(admin())))
            .andExpect(content().string(containsString("24시간 지남 1건")))
    }

    @Test
    @DisplayName("대시보드/퀴즈/시간/매칭 페이지가 렌더링된다")
    fun pagesRender() {
        mockMvc.perform(get("/admin").with(authentication(admin()))).andExpect(status().isOk)
        mockMvc.perform(get("/admin/quiz-sets").with(authentication(admin()))).andExpect(status().isOk)
        mockMvc.perform(get("/admin/quiz-sets/new").with(authentication(admin()))).andExpect(status().isOk)
        mockMvc.perform(get("/admin/time-override").with(authentication(admin()))).andExpect(status().isOk)
        mockMvc.perform(get("/admin/matching").with(authentication(admin()))).andExpect(status().isOk)
        mockMvc.perform(get("/admin/notices").with(authentication(admin()))).andExpect(status().isOk)
    }

    @Test
    @DisplayName("QA 도구가 켜져 있으면 상단바에 켜짐 배지가, 사이드바에 시간 조정·더미 관리·QA 콘솔 링크가 보인다")
    fun sidebarShowsQaLinksWhenQaToolsEnabled() {
        mockMvc.perform(get("/admin").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("QA 도구 켜짐")))
            .andExpect(content().string(containsString("href=\"/admin/time-override\"")))
            .andExpect(content().string(containsString("href=\"/admin/dummy\"")))
            .andExpect(content().string(containsString("href=\"/admin/qa\"")))
    }

    @Test
    @DisplayName("시스템 공지를 보내면 활성 회원에게 알림이 남고 이력에 기록된다")
    fun publishSystemNotice() {
        val active = memberRepository.save(MemberFixture.create(nickname = "활성", email = "active@ditto.pics", status = MemberStatus.ACTIVE))
        memberRepository.save(MemberFixture.create(nickname = "탈퇴", email = "left@ditto.pics", status = MemberStatus.LEFT))

        mockMvc.perform(
            post("/admin/notices").with(authentication(admin())).with(csrf())
                .param("title", "ditto가 업데이트됐어요").param("body", "이번에 달라진 점을 확인해보세요."),
        ).andExpect(status().is3xxRedirection)

        val notice = systemNoticeRepository.findAllByOrderByIdDesc().single()
        notice.targetCount shouldBe 1
        notice.recipientCount shouldBe 1
        notice.isSending shouldBe false
        notice.authorMemberId shouldBe ADMIN_MEMBER_ID
        notificationRepository.findAll().single().let {
            it.memberId shouldBe active.id
            it.type shouldBe NotificationType.SYSTEM_NOTICE
            it.targetId shouldBe notice.id
        }
    }

    @Test
    @DisplayName("공지 폼에서 고른 이동할 곳이 공지 링크로 남는다")
    fun publishSystemNoticeWithLinkOption() {
        mockMvc.perform(
            post("/admin/notices").with(authentication(admin())).with(csrf())
                .param("title", "이번 주 퀴즈가 열렸어요").param("linkOption", "CURRENT_QUIZ").param("customLink", "/ignored/"),
        ).andExpect(status().is3xxRedirection)

        systemNoticeRepository.findAllByOrderByIdDesc().single().deepLink shouldBe "/quiz/current/"
    }

    @Test
    @DisplayName("직접 입력을 고르면 입력한 링크가 공지 링크로 남고 이력 표에 보인다")
    fun publishSystemNoticeWithCustomLink() {
        mockMvc.perform(
            post("/admin/notices").with(authentication(admin())).with(csrf())
                .param("title", "새 공지").param("linkOption", "CUSTOM").param("customLink", " https://example.com/event "),
        ).andExpect(status().is3xxRedirection)

        systemNoticeRepository.findAllByOrderByIdDesc().single().deepLink shouldBe "https://example.com/event"
        mockMvc.perform(get("/admin/notices").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("https://example.com/event")))
    }

    @Test
    @DisplayName("직접 입력 링크가 비었거나 형식이 틀리면 보내지 않고 고른 값을 돌려준다")
    fun publishSystemNoticeRejectsInvalidCustomLink() {
        listOf("   ", "http://example.com/").forEach { customLink ->
            mockMvc.perform(
                post("/admin/notices").with(authentication(admin())).with(csrf())
                    .param("title", "새 공지").param("linkOption", "CUSTOM").param("customLink", customLink),
            )
                .andExpect(status().is3xxRedirection)
                .andExpect(flash().attributeExists("error"))
                .andExpect(flash().attribute("linkOption", SystemNoticeLinkOption.CUSTOM))
                .andExpect(flash().attribute("customLink", customLink))
        }

        systemNoticeRepository.count() shouldBe 0
    }

    @Test
    @DisplayName("제목이 비면 공지를 보내지 않고 오류 메시지와 입력값을 돌려준다")
    fun publishSystemNoticeRejectsBlankTitle() {
        mockMvc.perform(
            post("/admin/notices").with(authentication(admin())).with(csrf())
                .param("title", "   ").param("body", "쓰던 본문"),
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(flash().attributeExists("error"))
            .andExpect(flash().attribute("body", "쓰던 본문"))

        systemNoticeRepository.count() shouldBe 0
    }

    @Test
    @DisplayName("퀴즈셋을 문항과 함께 생성하고 상세·수정 화면을 조회한다")
    fun createWithQuizzesAndDetail() {
        mockMvc.perform(
            post("/admin/quiz-sets")
                .with(authentication(admin())).with(csrf())
                .param("category", "성격").param("title", "테스트 퀴즈셋")
                .param("description", "설명")
                .param("weekStartedOn", "2026-06-15")
                .param("matchingType", "ONE_TO_ONE").param("isActive", "true")
                .param("quizzes[0].question", "치약 짤 때?")
                .param("quizzes[0].choices[0].content", "아래부터")
                .param("quizzes[0].choices[1].content", "중간부터")
                .param("quizzes[1].question", "여행 계획은?")
                .param("quizzes[1].choices[0].content", "분 단위로")
                .param("quizzes[1].choices[1].content", "즉흥적으로"),
        ).andExpect(status().is3xxRedirection)

        val created = quizSetRepository.findAllByOrderByWeekStartedOnDescIdDesc().first { it.title == "테스트 퀴즈셋" }
        val quizzes = quizRepository.findByQuizSetIdOrderByDisplayOrderAsc(created.id)
        quizzes.map { it.displayOrder } shouldBe listOf(1, 2)
        quizzes.map { it.question } shouldBe listOf("치약 짤 때?", "여행 계획은?")
        quizChoiceRepository.findByQuizIdOrderByDisplayOrderAsc(quizzes[0].id)
            .map { it.displayOrder } shouldBe listOf(1, 2)

        mockMvc.perform(get("/admin/quiz-sets/{id}", created.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("/admin/quiz-sets/${created.id}/delete")))
        mockMvc.perform(get("/admin/quiz-sets/{id}/edit", created.id).with(authentication(admin())))
            .andExpect(status().isOk)
    }

    @Test
    @DisplayName("1:1 퀴즈셋 참여 현황은 저장된 후보·점수·신청 상태와 후보가 없는 이유를 그린다")
    fun quizSetParticipantsPersonalMatchingColumn() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create(matchingType = MatchingType.ONE_TO_ONE))
        val requester = saveCompletedMember(quizSet.id, "신청한회원")
        val receiver = saveCompletedMember(quizSet.id, "dummy-female-0001")
        matchCandidateRepository.save(MatchCandidate.create(requester, receiver, quizSet.id, 66.7, 2, 3))
        matchCandidateRepository.save(MatchCandidate.create(receiver, requester, quizSet.id, 66.7, 2, 3))
        personalMatchRepository.save(PersonalMatchFixture.create(requesterId = requester, receiverId = receiver, quizSetId = quizSet.id))
        val notCompleted = memberRepository.save(MemberFixture.create(nickname = "미완주회원", status = MemberStatus.ACTIVE)).id
        quizProgressRepository.save(QuizProgressFixture.create(memberId = notCompleted, quizSetId = quizSet.id, totalCount = 1))

        mockMvc.perform(get("/admin/quiz-sets/{id}/participants", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("매칭 후보를 만든 시각:")))
            .andExpect(content().string(containsString("dummy-female-0001 (#$receiver)")))
            .andExpect(content().string(containsString("/admin/quiz-sets/${quizSet.id}/participants?q=%23$receiver")))
            .andExpect(content().string(containsString("66.7 (2/3)")))
            .andExpect(content().string(containsString("<span class=\"badge caution\">신청함</span>")))
            .andExpect(content().string(containsString("<span class=\"badge caution\">신청 받음</span>")))
            .andExpect(content().string(containsString("<span class=\"muted\">퀴즈 미완료</span>")))
            .andExpect(content().string(containsString("→ 퀴즈를 끝까지 풀기")))
    }

    @Test
    @DisplayName("그룹 퀴즈셋 참여 현황은 그룹 점수·성사 여부·구성원 응답을 그린다")
    fun quizSetParticipantsGroupMatchingColumn() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create(matchingType = MatchingType.GROUP))
        val members = listOf("그룹원A", "그룹원B", "그룹원C").map { saveCompletedMember(quizSet.id, it) }
        val group = groupMatchRepository.save(GroupMatchFixture.create(quizSetId = quizSet.id, score = 75.0, acceptedCount = 1))
        groupMatchMemberRepository.save(GroupMatchMember.candidate(group.id, members[0]).also { it.accept() })
        members.drop(1).forEach { groupMatchMemberRepository.save(GroupMatchMember.candidate(group.id, it)) }

        mockMvc.perform(get("/admin/quiz-sets/{id}/participants", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("그룹 #${group.id} · 75.0 · 수락 1/3")))
            .andExpect(content().string(containsString("<span class=\"badge ok\">수락</span>")))
            .andExpect(content().string(containsString("<span class=\"badge caution\">대기</span>")))
    }

    @Test
    @DisplayName("퀴즈셋 참여 현황은 참여자 찾기 칸을 두고 행마다 회원 ID·닉네임을 싣는다")
    fun quizSetParticipantsSearchAttributes() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        val memberId = saveCompletedMember(quizSet.id, "찾을회원")
        val deletedMemberId = 99999L
        quizProgressRepository.save(QuizProgressFixture.create(memberId = deletedMemberId, quizSetId = quizSet.id, totalCount = 1))

        mockMvc.perform(get("/admin/quiz-sets/{id}/participants", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("id=\"participantSearch\"")))
            .andExpect(content().string(containsString("/admin/js/participant-search.js")))
            .andExpect(content().string(containsString("data-member-id=\"$memberId\"")))
            .andExpect(content().string(containsString("data-nickname=\"찾을회원\"")))
            .andExpect(content().string(containsString("data-member-id=\"$deletedMemberId\" class=\"participant-deleted\">")))
    }

    @Test
    @DisplayName("퀴즈셋 참여 현황은 정상 회원이 아닌 회원 상태만 한글 배지로 보여 준다")
    fun quizSetParticipantsInactiveMemberStatusBadge() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        saveCompletedMember(quizSet.id, "활동회원")
        val leftMemberId = memberRepository.save(MemberFixture.create(nickname = "탈퇴회원", status = MemberStatus.LEFT)).id
        quizProgressRepository.save(QuizProgressFixture.create(memberId = leftMemberId, quizSetId = quizSet.id, totalCount = 1))

        mockMvc.perform(get("/admin/quiz-sets/{id}/participants", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("<span class=\"badge neutral\">탈퇴</span>")))
            .andExpect(content().string(not(containsString(">ACTIVE<"))))
    }

    private fun saveCompletedMember(quizSetId: Long, nickname: String): Long {
        val memberId = memberRepository.save(MemberFixture.create(nickname = nickname, status = MemberStatus.ACTIVE)).id
        val progress = QuizProgressFixture.create(memberId = memberId, quizSetId = quizSetId, totalCount = 1)
        progress.recordAnswer()
        quizProgressRepository.save(progress)
        return memberId
    }

    @Test
    @DisplayName("퀴즈셋 참여 현황은 실회원·더미·삭제된 회원의 진행·프로필·고른 선택지를 그린다")
    fun quizSetParticipantsPage() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        val firstQuiz = quizRepository.save(QuizFixture.create(quizSetId = quizSet.id, question = "치약 짤 때?", displayOrder = 1))
        val secondQuiz = quizRepository.save(QuizFixture.create(quizSetId = quizSet.id, question = "여행 계획은?", displayOrder = 2))
        quizChoiceRepository.save(QuizChoiceFixture.create(quizId = firstQuiz.id, content = "아래부터", displayOrder = 1))
        val firstPicked = quizChoiceRepository.save(QuizChoiceFixture.create(quizId = firstQuiz.id, content = "중간부터", displayOrder = 2))
        val secondPicked = quizChoiceRepository.save(QuizChoiceFixture.create(quizId = secondQuiz.id, content = "즉흥적으로", displayOrder = 1))
        quizChoiceRepository.save(QuizChoiceFixture.create(quizId = secondQuiz.id, content = "분 단위로", displayOrder = 2))

        val dummy = memberRepository.save(
            MemberFixture.create(
                nickname = "dummy-female-1a2b",
                status = MemberStatus.ACTIVE,
                interests = setOf(Interest.MUSIC, Interest.TRAVEL),
                location = Location.SEOUL,
                job = Job.DESIGN,
                caricature = "/onboarding/profileimg/avatar/f3.svg",
            ),
        )
        val completed = QuizProgressFixture.create(memberId = dummy.id, quizSetId = quizSet.id, totalCount = 2)
        repeat(2) { completed.recordAnswer() }
        quizProgressRepository.save(completed)
        quizAnswerRepository.save(QuizAnswerFixture.create(memberId = dummy.id, quizId = firstQuiz.id, choiceId = firstPicked.id))
        quizAnswerRepository.save(QuizAnswerFixture.create(memberId = dummy.id, quizId = secondQuiz.id, choiceId = secondPicked.id))

        val real = memberRepository.save(
            MemberFixture.create(nickname = "실회원테스터", status = MemberStatus.ACTIVE, gender = Gender.FEMALE),
        )
        val inProgress = QuizProgressFixture.create(memberId = real.id, quizSetId = quizSet.id, totalCount = 2)
        inProgress.recordAnswer()
        quizProgressRepository.save(inProgress)
        quizAnswerRepository.save(QuizAnswerFixture.create(memberId = real.id, quizId = firstQuiz.id, choiceId = firstPicked.id))

        quizProgressRepository.save(QuizProgressFixture.create(memberId = 99999L, quizSetId = quizSet.id, totalCount = 2))

        // 요약 카드 라벨에도 같은 글자가 있어 배지는 마크업까지 넣어 확인한다.
        mockMvc.perform(get("/admin/quiz-sets/{id}/participants", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("dummy-female-1a2b")))
            .andExpect(content().string(containsString(">즉흥적으로<")))
            .andExpect(content().string(containsString(">f3<")))
            .andExpect(content().string(containsString("실회원테스터")))
            .andExpect(content().string(containsString("<span class=\"badge info\">실회원</span>")))
            .andExpect(content().string(containsString("<span class=\"badge ok\">완료</span>")))
            .andExpect(content().string(containsString("<span class=\"badge info\">진행 중</span>")))
            .andExpect(content().string(containsString("<span class=\"badge neutral\">시작 전</span>")))
            .andExpect(content().string(containsString("<span class=\"badge neutral\">삭제된 회원</span>")))
            .andExpect(content().string(containsString(">여성<")))
            .andExpect(content().string(containsString(">서울<")))
            .andExpect(content().string(containsString(">디자인<")))
            .andExpect(content().string(containsString("음악")))
            .andExpect(content().string(containsString("<li>여행 계획은?</li>")))
    }

    @Test
    @DisplayName("이번 주 매칭이 끝난 퀴즈셋 상세는 QA 도구 카드에 미리보기와 세 버튼을 보여 준다")
    fun quizSetDetailShowsQaTools() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        personalMatchRepository.save(PersonalMatchFixture.create(1L, 2L, quizSet.id))
        quizProgressRepository.save(QuizProgressFixture.create(memberId = 1L, quizSetId = quizSet.id))

        mockMvc.perform(get("/admin/quiz-sets/{id}", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("href=\"#qa-tools\"")))
            .andExpect(content().string(containsString("아래 도구가 모두 지우는 매칭 기록: 1:1 신청 1건")))
            .andExpect(content().string(containsString("참여 회원 1명의 답·진행을 지웁니다.")))
            .andExpect(content().string(containsString(">매칭 기록 초기화</button>")))
            .andExpect(content().string(containsString(">전체 답·진행 초기화</button>")))
            .andExpect(content().string(containsString(">퀴즈셋 강제 삭제</button>")))
    }

    @Test
    @DisplayName("매칭 전이어도 참여자가 있으면 QA 도구 카드에 답·진행 초기화만 보이고 실회원 수를 알린다")
    fun quizSetDetailBeforeMatchingShowsAnswerReset() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        saveCompletedMember(quizSet.id, "실회원참여자")
        saveCompletedMember(quizSet.id, "dummy-male-0001")

        mockMvc.perform(get("/admin/quiz-sets/{id}", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("id=\"qa-tools\"")))
            .andExpect(content().string(containsString("참여 회원 2명(실회원 1명)의 답·진행을 지웁니다.")))
            .andExpect(content().string(containsString("전체 답·진행 초기화는 실회원 1명의 답도 지웁니다.")))
            .andExpect(content().string(containsString("data-confirm=\"참여자 2명(실회원 1명)의 답·진행을 지웁니다. 퀴즈셋·문항은 남습니다.")))
            .andExpect(content().string(containsString("/admin/quiz-sets/${quizSet.id}/participants\">참여 현황</a>에서 회원별로 초기화하세요.")))
            .andExpect(content().string(containsString(">전체 답·진행 초기화</button>")))
            .andExpect(content().string(not(containsString(">매칭 기록 초기화</button>"))))
            .andExpect(content().string(not(containsString(">퀴즈셋 강제 삭제</button>"))))
    }

    @Test
    @DisplayName("지난 주 퀴즈셋 상세는 초기화 버튼 대신 강제 삭제 안내를 보여 준다")
    fun pastWeekQuizSetDetailHidesReset() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        personalMatchRepository.save(PersonalMatchFixture.create(1L, 2L, quizSet.id))

        mockMvc.perform(get("/admin/quiz-sets/{id}", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(not(containsString(">매칭 기록 초기화</button>"))))
            .andExpect(content().string(not(containsString("서버 시각을 그 주 목요일"))))
            .andExpect(content().string(not(containsString("아래 안내대로 시간 조정을 쓰면"))))
            .andExpect(content().string(containsString("이번 주 퀴즈셋만 초기화할 수 있습니다.")))
            .andExpect(content().string(containsString(">퀴즈셋 강제 삭제</button>")))
    }

    @Test
    @DisplayName("참여자도 매칭 기록도 없는 퀴즈셋 상세에는 QA 도구 카드가 없다")
    fun quizSetWithoutMatchingHasNoQaTools() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())

        mockMvc.perform(get("/admin/quiz-sets/{id}", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(not(containsString("id=\"qa-tools\""))))
    }

    @Test
    @DisplayName("매칭 기록 초기화는 매칭 기록만 지우고 상세로 돌아간다")
    fun resetQuizSetMatching() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        personalMatchRepository.save(PersonalMatchFixture.create(1L, 2L, quizSet.id))

        mockMvc.perform(post("/admin/quiz-sets/{id}/qa/reset-matching", quizSet.id).with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}"))
            .andExpect(flash().attributeExists("message"))

        personalMatchRepository.existsByQuizSetId(quizSet.id) shouldBe false
        quizSetRepository.existsById(quizSet.id) shouldBe true
    }

    @Test
    @DisplayName("전체 답·진행 초기화는 매칭 기록과 답·진행을 지우고 퀴즈셋은 남긴 채 상세로 돌아간다")
    fun resetQuizSetAnswers() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        val memberId = saveCompletedMember(quizSet.id, "dummy-male-0001")
        personalMatchRepository.save(PersonalMatchFixture.create(memberId, 2L, quizSet.id))

        mockMvc.perform(post("/admin/quiz-sets/{id}/qa/reset-answers", quizSet.id).with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}"))
            .andExpect(flash().attribute("message", containsString("답·진행을 초기화했습니다. 참여자 1명")))
            .andExpect(flash().attribute("message", containsString("다시 하려면 퀴즈 기간(월~수)에 다시 풀고")))

        quizProgressRepository.findByMemberIdAndQuizSetId(memberId, quizSet.id) shouldBe null
        personalMatchRepository.existsByQuizSetId(quizSet.id) shouldBe false
        quizSetRepository.existsById(quizSet.id) shouldBe true
    }

    @Test
    @DisplayName("이번 주 매칭 전 퀴즈셋 참여 현황은 행마다 답·진행 초기화 버튼을 보여 준다")
    fun quizSetParticipantsShowsMemberReset() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        saveCompletedMember(quizSet.id, "dummy-male-0001")

        mockMvc.perform(get("/admin/quiz-sets/{id}/participants", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString(">답·진행 초기화</button>")))
    }

    @Test
    @DisplayName("매칭이 진행된 퀴즈셋 참여 현황은 행별 초기화 버튼 대신 상세 QA 도구로 안내한다")
    fun matchedQuizSetParticipantsHidesMemberReset() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        val memberId = saveCompletedMember(quizSet.id, "dummy-male-0001")
        personalMatchRepository.save(PersonalMatchFixture.create(memberId, 2L, quizSet.id))

        mockMvc.perform(get("/admin/quiz-sets/{id}/participants", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(not(containsString(">답·진행 초기화</button>"))))
            .andExpect(content().string(containsString("매칭이 진행된 퀴즈셋은 회원별로 초기화할 수 없습니다.")))
            .andExpect(content().string(containsString("/admin/quiz-sets/${quizSet.id}#qa-tools")))
    }

    @Test
    @DisplayName("회원별 답·진행 초기화는 그 회원의 답·진행만 지우고 참여 현황으로 돌아간다")
    fun resetMemberQuizAnswers() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        val target = saveCompletedMember(quizSet.id, "dummy-male-0001")
        val other = saveCompletedMember(quizSet.id, "dummy-male-0002")

        mockMvc.perform(
            post("/admin/quiz-sets/{id}/qa/members/{memberId}/reset-answers", quizSet.id, target)
                .with(authentication(admin())).with(csrf()),
        )
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}/participants"))
            .andExpect(flash().attribute("message", containsString("dummy-male-0001 (#$target)의 답·진행을 초기화했습니다.")))

        quizProgressRepository.findByMemberIdAndQuizSetId(target, quizSet.id) shouldBe null
        quizProgressRepository.findByMemberIdAndQuizSetId(other, quizSet.id) shouldNotBe null
    }

    @Test
    @DisplayName("검색한 채 회원별 초기화를 하면 같은 검색어로 참여 현황에 돌아간다")
    fun resetMemberQuizAnswersKeepsSearchQuery() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        val target = saveCompletedMember(quizSet.id, "dummy-male-0001")

        mockMvc.perform(
            post("/admin/quiz-sets/{id}/qa/members/{memberId}/reset-answers", quizSet.id, target)
                .param("q", " 홍 길동 ")
                .with(authentication(admin())).with(csrf()),
        )
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}/participants?q=%ED%99%8D%20%EA%B8%B8%EB%8F%99"))
    }

    @Test
    @DisplayName("초기화한 회원만 #ID로 찾던 중이면 검색어 없이 참여 현황에 돌아간다")
    fun resetMemberQuizAnswersDropsSearchForResetMember() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        val target = saveCompletedMember(quizSet.id, "dummy-male-0001")

        mockMvc.perform(
            post("/admin/quiz-sets/{id}/qa/members/{memberId}/reset-answers", quizSet.id, target)
                .param("q", "#$target")
                .with(authentication(admin())).with(csrf()),
        )
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}/participants"))
    }

    @Test
    @DisplayName("검색어가 공백뿐이면 회원별 초기화 뒤 검색어 없이 참여 현황에 돌아간다")
    fun resetMemberQuizAnswersIgnoresBlankSearch() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())
        val target = saveCompletedMember(quizSet.id, "dummy-male-0001")

        mockMvc.perform(
            post("/admin/quiz-sets/{id}/qa/members/{memberId}/reset-answers", quizSet.id, target)
                .param("q", "   ")
                .with(authentication(admin())).with(csrf()),
        )
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}/participants"))
    }

    @Test
    @DisplayName("회원별 초기화가 거부되면 참여 현황으로 돌아가 이유를 보여 준다")
    fun resetMemberQuizAnswersRejected() {
        val quizSet = quizSetRepository.save(QuizSetFixture.currentWeek())

        mockMvc.perform(
            post("/admin/quiz-sets/{id}/qa/members/{memberId}/reset-answers", quizSet.id, 99999L)
                .param("q", "#99999")
                .with(authentication(admin())).with(csrf()),
        )
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}/participants?q=%2399999"))
            .andExpect(flash().attribute("error", containsString("이 퀴즈셋에 참여하지 않은 회원입니다.")))
    }

    @Test
    @DisplayName("강제 삭제는 매칭이 끝난 퀴즈셋도 지우고 목록으로 돌아간다")
    fun forceDeleteQuizSet() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        personalMatchRepository.save(PersonalMatchFixture.create(1L, 2L, quizSet.id))

        mockMvc.perform(post("/admin/quiz-sets/{id}/qa/force-delete", quizSet.id).with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/quiz-sets"))
            .andExpect(flash().attribute("message", containsString("퀴즈셋을 강제 삭제했습니다: #${quizSet.id}(${quizSet.title}).")))

        quizSetRepository.existsById(quizSet.id) shouldBe false
    }

    @Test
    @DisplayName("없는 퀴즈셋에 QA 도구를 쓰면 목록으로 돌아가 오류를 보여 준다")
    fun qaToolsOnMissingQuizSet() {
        mockMvc.perform(post("/admin/quiz-sets/{id}/qa/reset-matching", 99999L).with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/quiz-sets"))
            .andExpect(flash().attributeExists("error"))
    }

    @Test
    @DisplayName("퀴즈셋 활성/비활성/삭제")
    fun quizSetMutations() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create(isActive = false))
        val id = quizSet.id

        mockMvc.perform(post("/admin/quiz-sets/{id}/activate", id).with(authentication(admin())).with(csrf()))
            .andExpect(status().is3xxRedirection)
        mockMvc.perform(post("/admin/quiz-sets/{id}/deactivate", id).with(authentication(admin())).with(csrf()))
            .andExpect(status().is3xxRedirection)
        mockMvc.perform(post("/admin/quiz-sets/{id}/delete", id).with(authentication(admin())).with(csrf()))
            .andExpect(status().is3xxRedirection)
    }

    @Test
    @DisplayName("매칭이 진행된 퀴즈셋은 삭제 버튼 대신 안내를 보이고, 삭제 요청은 상세로 돌려보내 사유를 알린다")
    fun matchedQuizSetDeletionRejected() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create(isActive = false))
        groupMatchRepository.save(GroupMatchFixture.create(quizSetId = quizSet.id))

        mockMvc.perform(get("/admin/quiz-sets/{id}", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("매칭이 진행된 퀴즈셋이라 삭제할 수 없습니다")))
            .andExpect(content().string(not(containsString("/admin/quiz-sets/${quizSet.id}/delete"))))
        mockMvc.perform(post("/admin/quiz-sets/{id}/delete", quizSet.id).with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}"))
            .andExpect(flash().attribute("error", containsString("매칭이 진행된 퀴즈셋은 삭제할 수 없습니다")))

        quizSetRepository.existsById(quizSet.id) shouldBe true
    }

    @Test
    @DisplayName("같은 주에 활성 퀴즈셋이 있으면 활성화 요청은 상세로 돌려보내 사유를 알린다")
    fun duplicatedActivationRejected() {
        quizSetRepository.save(QuizSetFixture.create(isActive = true))
        val quizSet = quizSetRepository.save(QuizSetFixture.create(isActive = false))

        mockMvc.perform(post("/admin/quiz-sets/{id}/activate", quizSet.id).with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/quiz-sets/${quizSet.id}"))
            .andExpect(flash().attribute("error", containsString("이미 활성화된")))

        quizSetRepository.findById(quizSet.id).get().isActive shouldBe false
    }

    @Test
    @DisplayName("시간 조정을 켜면 모든 화면 상단바에 조정 시각이 보이고, 끄면 사라진다")
    fun timeOverride() {
        mockMvc.perform(
            post("/admin/time-override").with(authentication(admin())).with(csrf())
                .param("dateTime", "2026-06-18T09:00"),
        ).andExpect(status().is3xxRedirection)
            .andExpect(flash().attribute("message", "서버 시각을 맞췄습니다: 2026-06-18 09:00"))
        mockMvc.perform(get("/admin/reports").with(authentication(admin())))
            .andExpect(content().string(containsString("시간 조정 중 · 2026-06-18 09:00")))
        // 조정 시각이 실제보다 과거라 끄면 마감을 넘겨 앞으로 간다. 끄기에 확인을 붙이고, 직접 고를 때 비교할 경계를 내린다.
        mockMvc.perform(get("/admin/time-override").with(authentication(admin())))
            .andExpect(content().string(containsString("data-now=\"2026-06-18T09:00\"")))
            .andExpect(content().string(containsString("data-group-deadline=\"2026-06-19T00:00\"")))
            .andExpect(content().string(containsString("data-chat-end=\"2026-06-22T00:00\"")))
            .andExpect(content().string(stringContainsInOrder("data-confirm=\"끄면 실제 시각으로 돌아갑니다.", "되돌릴 수 없습니다. 끌까요?\"")))

        mockMvc.perform(post("/admin/time-override/disable").with(authentication(admin())).with(csrf()))
            .andExpect(status().is3xxRedirection)
            .andExpect(flash().attribute("message", "시간 조정을 껐습니다. 실제 시각을 씁니다."))
        mockMvc.perform(get("/admin/reports").with(authentication(admin())))
            .andExpect(content().string(not(containsString("시간 조정 중"))))
    }

    @Test
    @DisplayName("시간 조정이 꺼져 있으면 끄기 버튼은 확인 없이 바로 끈다")
    fun timeOverrideDisableWithoutConfirmWhenOff() {
        mockMvc.perform(get("/admin/time-override").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(not(containsString("data-confirm="))))
    }

    @Test
    @DisplayName("정기 매칭 지금 돌리기는 매칭 화면으로 돌아와 결과를 알린다")
    fun runScheduledMatching() {
        mockMvc.perform(post("/admin/matching/run-scheduled").with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/matching"))
            .andExpect(flash().attribute("message", "정기 매칭을 지금 돌렸습니다."))
    }

    @Test
    @DisplayName("시크릿 매칭 지금 돌리기는 돌릴 것이 없으면 안내만 하고 매칭 화면으로 돌아간다")
    fun runSecretRoundWithNothingToRun() {
        // 실제 시각에 따라 라운드 없음 또는 셋 없음 안내가 나온다. 둘 다 notice 다.
        mockMvc.perform(post("/admin/matching/run-secret-round").with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/matching"))
            .andExpect(flash().attributeExists("notice"))
    }

    @Test
    @DisplayName("시크릿 매칭 안내 알림 보내기는 이번 주 1:1 퀴즈셋이 없으면 보내지 않았다고 알린다")
    fun sendSecretReminderWithoutQuizSet() {
        mockMvc.perform(post("/admin/matching/send-secret-reminder").with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/matching"))
            .andExpect(flash().attribute("notice", containsString("이번 주 1:1 퀴즈셋이 없거나 남은 시크릿 매칭 라운드가 없어 보내지 않았습니다.")))
    }

    @Test
    @DisplayName("더미 관리 페이지 렌더 + 만들기/삭제")
    fun dummyPage() {
        mockMvc.perform(get("/admin/dummy").with(authentication(admin()))).andExpect(status().isOk)

        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        val quiz = quizRepository.save(QuizFixture.create(quizSetId = quizSet.id, displayOrder = 1))
        quizChoiceRepository.save(QuizChoiceFixture.create(quizId = quiz.id, content = "A", displayOrder = 1))
        quizChoiceRepository.save(QuizChoiceFixture.create(quizId = quiz.id, content = "B", displayOrder = 2))

        mockMvc.perform(
            post("/admin/dummy").with(authentication(admin())).with(csrf())
                .param("quizSetId", quizSet.id.toString())
                .param("maleCount", "2").param("femaleCount", "2")
                .param("minAge", "20").param("maxAge", "30"),
        ).andExpect(status().is3xxRedirection)
            .andExpect(flash().attribute("createdQuizSetId", quizSet.id))
        mockMvc.perform(get("/admin/dummy").with(authentication(admin())).flashAttr("createdQuizSetId", quizSet.id))
            .andExpect(content().string(containsString("/admin/quiz-sets/${quizSet.id}/participants")))

        mockMvc.perform(post("/admin/dummy/clear").with(authentication(admin())).with(csrf()))
            .andExpect(status().is3xxRedirection)
    }

    @Test
    @DisplayName("검색어에 @가 있으면 이메일로 찾아 권한을 바꿀 수 있는 표를 그린다")
    fun memberSearchByEmail() {
        memberRepository.save(MemberFixture.create(nickname = "m1", email = "dup@ditto.pics", role = MemberRole.USER))
        memberRepository.save(MemberFixture.create(nickname = "m2", email = "dup@ditto.pics", role = MemberRole.ADMIN))

        mockMvc.perform(get("/admin/members").param("q", "dup@ditto.pics").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(stringContainsInOrder(">m1<", ">m2<", "<h2>현재 관리자")))
            .andExpect(content().string(containsString(">관리자</option>")))
    }

    @Test
    @DisplayName("이메일로 찾은 회원이 없으면 전체를 정확히 입력하라고 안내한다")
    fun memberSearchByEmailNoMatch() {
        val noMatchGuide = "이메일 전체를 정확히 입력하세요."

        mockMvc.perform(get("/admin/members").with(authentication(admin())))
            .andExpect(content().string(not(containsString(noMatchGuide))))
        mockMvc.perform(get("/admin/members").param("q", "nobody@ditto.pics").with(authentication(admin())))
            .andExpect(content().string(containsString(noMatchGuide)))
    }

    @Test
    @DisplayName("예전 링크의 email 파라미터도 하나뿐인 검색창으로 받는다")
    fun memberSearchAcceptsLegacyEmailParam() {
        memberRepository.save(MemberFixture.create(nickname = "예전링크", email = "keep@ditto.pics"))

        mockMvc.perform(get("/admin/members").param("email", "keep@ditto.pics").with(authentication(admin())))
            .andExpect(content().string(containsString("name=\"q\" value=\"keep@ditto.pics\"")))
            .andExpect(content().string(containsString(">예전링크<")))
    }

    @Test
    @DisplayName("이메일 검색에서 퀴즈 현황에 갔다가 돌아오면 그 이메일 검색으로 돌아온다")
    fun memberQuizzesBackToEmailSearch() {
        val member = memberRepository.save(MemberFixture.create(nickname = "이메일회원", email = "back@ditto.pics"))

        mockMvc.perform(get("/admin/members").param("q", "back@ditto.pics").with(authentication(admin())))
            .andExpect(content().string(containsString("/admin/members/${member.id}/quizzes?q=back@ditto.pics")))
            .andExpect(content().string(containsString("/admin/members/${member.id}/sanctions")))
        mockMvc.perform(get("/admin/members/{id}/quizzes", member.id).param("q", "back@ditto.pics").with(authentication(admin())))
            .andExpect(content().string(containsString("href=\"/admin/members?q=back@ditto.pics\"")))
    }

    @Test
    @DisplayName("회원 관리에서 닉네임 부분 일치로 회원을 찾는다")
    fun memberSearchByNickname() {
        val member = memberRepository.save(MemberFixture.create(nickname = "찾을회원", email = "find@ditto.pics"))

        mockMvc.perform(get("/admin/members").param("q", "을회").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("#${member.id}")))
            .andExpect(content().string(not(containsString("find@ditto.pics"))))
    }

    @Test
    @DisplayName("닉네임이나 #ID로 찾은 회원에도 권한 바꾸기 폼을 그린다")
    fun memberSearchByNicknameOrIdShowsRoleForm() {
        val member = memberRepository.save(
            MemberFixture.create(nickname = "권한바꿀회원", email = "role@ditto.pics", role = MemberRole.USER),
        )
        val roleFormAction = "/admin/members/${member.id}/role"

        listOf("바꿀회", "#${member.id}").forEach { query ->
            mockMvc.perform(get("/admin/members").param("q", query).with(authentication(admin())))
                .andExpect(status().isOk)
                .andExpect(content().string(containsString(roleFormAction)))
                .andExpect(content().string(containsString("<option value=\"USER\" selected=\"selected\">일반 회원</option>")))
                .andExpect(content().string(containsString("data-dummy=\"false\"")))
                .andExpect(content().string(containsString("data-current-role=\"USER\"")))
                .andExpect(content().string(not(containsString("role@ditto.pics"))))
        }
    }

    @Test
    @DisplayName("회원 관리에서 맞는 회원이 없으면 #ID로 찾으라고 안내한다")
    fun memberSearchNoMatch() {
        mockMvc.perform(get("/admin/members").param("q", "없는닉네임").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("회원 ID로 찾으려면 #123처럼 #을 붙이세요.")))
    }

    @Test
    @DisplayName("관리자가 없으면 빈 관리자 표를 그리지 않는다")
    fun memberPageWithoutAdmins() {
        mockMvc.perform(get("/admin/members").with(authentication(admin())))
            .andExpect(content().string(containsString("관리자가 없습니다.")))
            .andExpect(content().string(not(containsString("권한 바꾸기 설명"))))
    }

    @Test
    @DisplayName("회원 검색 결과와 참여 현황에서 회원별 퀴즈 현황으로 넘어간다")
    fun memberQuizzesLinks() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        val memberId = saveCompletedMember(quizSet.id, "링크회원")

        mockMvc.perform(get("/admin/members").param("q", "링크").with(authentication(admin())))
            .andExpect(content().string(containsString("/admin/members/$memberId/quizzes?q=%EB%A7%81%ED%81%AC")))
        mockMvc.perform(get("/admin/quiz-sets/{id}/participants", quizSet.id).with(authentication(admin())))
            .andExpect(content().string(containsString("/admin/members/$memberId/quizzes")))
    }

    @Test
    @DisplayName("검색어가 없으면 전체 회원을 이메일 없이 그리고, 상태 필터로 좁힌다")
    fun memberListShowsAllMembers() {
        val active = memberRepository.save(
            MemberFixture.create(nickname = "전체회원", email = "all@ditto.pics", status = MemberStatus.ACTIVE),
        )
        val banned = memberRepository.save(MemberFixture.create(nickname = "차단회원", status = MemberStatus.BANNED))

        mockMvc.perform(get("/admin/members").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(stringContainsInOrder("전체 회원", "정상 1", "영구 차단 1", ">차단회원<", ">전체회원<")))
            .andExpect(content().string(containsString("href=\"/admin/members/${active.id}\"")))
            .andExpect(content().string(containsString("href=\"/admin/members/${banned.id}/sanctions\"")))
            .andExpect(content().string(not(containsString("all@ditto.pics"))))
            .andExpect(content().string(not(containsString("다음 쪽"))))
        mockMvc.perform(get("/admin/members").param("status", "BANNED").with(authentication(admin())))
            .andExpect(content().string(containsString(">차단회원<")))
            .andExpect(content().string(not(containsString(">전체회원<"))))
        mockMvc.perform(get("/admin/members").param("q", "전체").with(authentication(admin())))
            .andExpect(content().string(not(containsString("member-status-filter"))))
    }

    @Test
    @DisplayName("전체 회원이 한 쪽을 넘으면 고른 상태를 유지한 채 다음 쪽으로 넘어간다")
    fun memberListPaging() {
        val members = (0..AdminMemberListService.PAGE_SIZE).map {
            memberRepository.save(MemberFixture.create(nickname = "쪽회원$it", status = MemberStatus.ACTIVE))
        }
        val nextPagePath = "/admin/members?status=ACTIVE&amp;cursor=${members[1].id}"

        mockMvc.perform(get("/admin/members").param("status", "ACTIVE").with(authentication(admin())))
            .andExpect(content().string(containsString("href=\"$nextPagePath\"")))
            .andExpect(content().string(not(containsString(">쪽회원0<"))))
            .andExpect(content().string(not(containsString("맨 처음으로"))))
        mockMvc.perform(
            get("/admin/members").param("status", "ACTIVE").param("cursor", "${members[1].id}").with(authentication(admin())),
        )
            .andExpect(content().string(containsString(">쪽회원0<")))
            .andExpect(content().string(containsString("맨 처음으로")))
            .andExpect(content().string(not(containsString("다음 쪽"))))
        // 상태를 고르지 않은 쪽 링크는 status 가 빈 값으로 온다.
        mockMvc.perform(get("/admin/members").param("status", "").param("cursor", "${members[1].id}").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString(">쪽회원0<")))
    }

    @Test
    @DisplayName("회원 평가·신고 화면은 받은 평가 원문과 신고를 그리고 신고 검토·제재 관리·퀴즈 현황으로 이어진다")
    fun memberDetailPage() {
        val member = memberRepository.save(MemberFixture.create(nickname = "상세회원", status = MemberStatus.ACTIVE))
        val author = memberRepository.save(MemberFixture.create(nickname = "평가쓴회원", status = MemberStatus.ACTIVE))
        val review = memberReviewRepository.save(MemberReviewFixture.create(authorMemberId = author.id))
        val answer = ReviewAnswerFixture.pending(memberReviewId = review.id, reviewedMemberId = member.id)
        answer.answer(
            ReviewAnswerContent.of(MeetingStatus.NO_REPLY, 2, "<b>답장</b>이 없어요"),
            LocalDateTime.of(2026, 4, 13, 9, 30),
        )
        reviewAnswerRepository.save(answer)
        val report = memberReportRepository.save(MemberReportFixture.create(reporterId = author.id, reportedMemberId = member.id))

        mockMvc.perform(get("/admin/members/{id}", member.id).param("q", "상세").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(
                content().string(
                    stringContainsInOrder(
                        "누적 제재", "0건", "검토 대기 신고", "1건", "받은 평가", "평균 2.0점", "2점", "평가쓴회원", "답장이 없었어요",
                        "2026-04-13 09:30", "쓴 평가가 없습니다.", "받은 신고", "검토 대기", "검토하기", "보낸 신고가 없습니다.",
                    ),
                ),
            )
            .andExpect(content().string(containsString("&lt;b&gt;답장&lt;/b&gt;이 없어요")))
            .andExpect(content().string(containsString("href=\"/admin/reports/${report.id}\"")))
            .andExpect(content().string(containsString("href=\"/admin/members/${author.id}\"")))
            .andExpect(content().string(containsString("href=\"/admin/members/${member.id}/sanctions\"")))
            .andExpect(content().string(containsString("href=\"/admin/members/${member.id}/quizzes?q=%EC%83%81%EC%84%B8\"")))
            .andExpect(content().string(containsString("href=\"/admin/members?q=%EC%83%81%EC%84%B8\"")))
    }

    @Test
    @DisplayName("회원 평가·신고 화면은 만남 상태가 없는 평가에 나간 이유를, 시간 만료 평가에 지속 의향을 보여 준다")
    fun memberDetailPageChatEndAnswers() {
        val version = MemberReview.CHAT_END_QUESTION_VERSION
        val member = memberRepository.save(MemberFixture.create(nickname = "작성회원", status = MemberStatus.ACTIVE))
        listOf(
            ReviewAnswerContent.of(null, 2, null, version, exitReason = ExitReason.NO_TOPIC),
            ReviewAnswerContent.of(MeetingStatus.CHAT_ONLY, 4, null, version, wantsToContinue = false),
        ).forEachIndexed { index, content ->
            val review = memberReviewRepository.save(
                MemberReviewFixture.create(authorMemberId = member.id, chatRoomId = 100L + index),
            )
            val answer = ReviewAnswerFixture.pending(memberReviewId = review.id, reviewedMemberId = 99999L)
            // 최근에 낸 순으로 그려서 나간 이유가 먼저 오게 한다.
            answer.answer(content, LocalDateTime.of(2026, 4, 13, 9, 30).minusHours(index.toLong()))
            reviewAnswerRepository.save(answer)
        }

        mockMvc.perform(get("/admin/members/{id}", member.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(
                content().string(
                    stringContainsInOrder("쓴 평가", "나간 이유: 대화할 소재가 부족했어요", "채팅만 했어요", "여기까지가 좋음"),
                ),
            )
    }

    @Test
    @DisplayName("회원 평가·신고 화면은 쓴 평가와 보낸 신고도 그리고, 지워진 상대는 링크 없이 보여 준다")
    fun memberDetailPageWrittenSideAndDeletedCounterpart() {
        val deletedMemberId = 99999L
        val member = memberRepository.save(MemberFixture.create(nickname = "작성회원", status = MemberStatus.ACTIVE))
        val target = memberRepository.save(MemberFixture.create(nickname = "대상회원", status = MemberStatus.ACTIVE))
        val review = memberReviewRepository.save(MemberReviewFixture.create(authorMemberId = member.id))
        listOf(target.id, deletedMemberId).forEach { reviewedMemberId ->
            val answer = ReviewAnswerFixture.pending(memberReviewId = review.id, reviewedMemberId = reviewedMemberId)
            answer.answer(ReviewAnswerContent.of(MeetingStatus.CHAT_ONLY, 4, null), LocalDateTime.of(2026, 4, 13, 9, 30))
            reviewAnswerRepository.save(answer)
        }
        memberReportRepository.save(MemberReportFixture.create(reporterId = member.id, reportedMemberId = deletedMemberId))

        mockMvc.perform(get("/admin/members/{id}", member.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(
                content().string(
                    stringContainsInOrder(
                        "받은 평가가 없습니다.", "쓴 평가", "평균 4.0점", "평가 대상", "코멘트 없음", ">대상회원<", "(탈퇴한 회원 #99999)",
                        "받은 신고가 없습니다.", "보낸 신고", "피신고자", "(탈퇴한 회원 #99999)", "검토하기",
                    ),
                ),
            )
            .andExpect(content().string(not(containsString("/admin/members/$deletedMemberId"))))
    }

    @Test
    @DisplayName("전체 목록에서 들어온 회원 화면은 전체 목록으로 돌아가고, 없는 회원이면 안내와 함께 목록으로 보낸다")
    fun memberDetailBackToListAndMissingMember() {
        val member = memberRepository.save(MemberFixture.create(nickname = "목록회원"))

        mockMvc.perform(get("/admin/members/{id}", member.id).with(authentication(admin())))
            .andExpect(content().string(containsString("href=\"/admin/members\">← 회원 관리</a>")))
        mockMvc.perform(get("/admin/members/{id}", 99999L).with(authentication(admin())))
            .andExpect(redirectedUrl("/admin/members"))
            .andExpect(flash().attribute("error", "없는 회원입니다: #99999"))
    }

    @Test
    @DisplayName("회원별 퀴즈 현황은 참여한 셋의 진행·매칭과 참여하지 않은 셋을 함께 그린다")
    fun memberQuizzesPage() {
        val joined = quizSetRepository.save(QuizSetFixture.create(title = "참여한 셋"))
        val skipped = quizSetRepository.save(
            QuizSetFixture.create(
                title = "건너뛴 셋",
                startDate = LocalDateTime.of(2026, 3, 30, 0, 0),
                endDate = LocalDateTime.of(2026, 4, 1, 0, 0),
            ),
        )
        val memberId = memberRepository.save(MemberFixture.create(nickname = "현황회원", status = MemberStatus.ACTIVE)).id
        quizProgressRepository.save(QuizProgressFixture.create(memberId = memberId, quizSetId = joined.id, totalCount = 3))

        mockMvc.perform(get("/admin/members/{id}/quizzes", memberId).param("q", "현황").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("현황회원")))
            .andExpect(content().string(containsString("참여 1 / 전체 2")))
            .andExpect(content().string(containsString("/admin/members?q=%ED%98%84%ED%99%A9")))
            .andExpect(content().string(containsString("건너뛴 셋")))
            .andExpect(content().string(containsString("참여 안 함")))
            .andExpect(content().string(containsString("0/3")))
            .andExpect(content().string(containsString("<span class=\"muted\">퀴즈 미완료</span>")))
            .andExpect(content().string(not(containsString("ONE_TO_ONE"))))
            .andExpect(content().string(containsString("/admin/quiz-sets/${joined.id}/participants?q=%23$memberId")))
            .andExpect(content().string(containsString("/admin/quiz-sets/${skipped.id}\"")))
    }

    @Test
    @DisplayName("회원별 퀴즈 현황에서 1:1 후보가 없으면 그 셋 참여 현황으로 이유를 보러 간다")
    fun memberQuizzesPoolReasonLink() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create(matchingType = MatchingType.ONE_TO_ONE))
        val memberId = saveCompletedMember(quizSet.id, "후보없음회원")

        mockMvc.perform(get("/admin/members/{id}/quizzes", memberId).with(authentication(admin())))
            .andExpect(content().string(containsString("후보 없음")))
            .andExpect(
                content().string(
                    containsString("href=\"/admin/quiz-sets/${quizSet.id}/participants?q=%23$memberId\">참여 현황에서 이유 보기</a>"),
                ),
            )
    }

    @Test
    @DisplayName("회원 권한 변경 후 검색어 유지 리다이렉트")
    fun memberRoleChange() {
        val member = memberRepository.save(
            MemberFixture.create(nickname = "rolechg", email = "role@ditto.pics", role = MemberRole.USER),
        )

        mockMvc.perform(
            post("/admin/members/{id}/role", member.id).with(authentication(admin())).with(csrf())
                .param("role", "ADMIN").param("q", "rolechg"),
        )
            .andExpect(redirectedUrl("/admin/members?q=rolechg"))
            .andExpect(flash().attribute("message", "회원 #${member.id}의 권한을 바꿨습니다: 관리자"))
    }

    @Test
    @DisplayName("#ID로 찾아 권한을 바꾸면 같은 #ID 검색으로 돌아온다")
    fun memberRoleChangeKeepsIdQuery() {
        val member = memberRepository.save(MemberFixture.create(nickname = "idrolechg", email = "idrole@ditto.pics"))

        mockMvc.perform(
            post("/admin/members/{id}/role", member.id).with(authentication(admin())).with(csrf())
                .param("role", "ADMIN").param("q", "#${member.id}"),
        )
            .andExpect(redirectedUrl("/admin/members?q=%23${member.id}"))
    }

    @Test
    @DisplayName("본인 권한은 화면에서 바꿀 수 없고, 직접 요청해도 거부한다")
    fun memberRoleSelfRowLocked() {
        val me = memberRepository.save(MemberFixture.create(nickname = "본인관리자", email = "me@ditto.pics", role = MemberRole.ADMIN))
        val myAuthentication = UsernamePasswordAuthenticationToken(
            AdminPrincipal(me.id, "본인관리자", "me@ditto.pics"),
            null,
            listOf(SimpleGrantedAuthority("ROLE_ADMIN")),
        )

        mockMvc.perform(get("/admin/members").with(authentication(myAuthentication)))
            .andExpect(content().string(containsString("<span class=\"muted\">본인</span>")))
            .andExpect(content().string(not(containsString("/admin/members/${me.id}/role"))))
        mockMvc.perform(
            post("/admin/members/{id}/role", me.id).with(authentication(myAuthentication)).with(csrf()).param("role", "USER"),
        )
            .andExpect(flash().attribute("error", "본인 권한은 바꿀 수 없습니다."))
        memberRepository.findById(me.id).get().role shouldBe MemberRole.ADMIN
    }

    @Test
    @DisplayName("회원 검색 결과는 권한을 일반 회원·관리자로 보여 준다")
    fun memberSearchShowsRoleLabels() {
        memberRepository.save(MemberFixture.create(nickname = "rolelabel", email = "label@ditto.pics", role = MemberRole.USER))

        mockMvc.perform(get("/admin/members").param("email", "label@ditto.pics").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString(">일반 회원</span>")))
            .andExpect(content().string(containsString(">관리자</option>")))
    }

    @Test
    @DisplayName("제재 관리 화면은 회원 상태마다 한글 배지를 보여 준다")
    fun memberStatusBadgeLabels() {
        val expectedBadges = mapOf(
            MemberStatus.ACTIVE to "<span class=\"badge neutral\">정상</span>",
            MemberStatus.PENDING to "<span class=\"badge neutral\">가입 미완료</span>",
            MemberStatus.SUSPENDED to "<span class=\"badge danger\">이용 정지</span>",
            MemberStatus.BANNED to "<span class=\"badge danger\">영구 차단</span>",
            MemberStatus.LEFT to "<span class=\"badge neutral\">탈퇴</span>",
        )

        expectedBadges.forEach { (memberStatus, badge) ->
            val member = memberRepository.save(MemberFixture.create(nickname = "상태-${memberStatus.name}", status = memberStatus))

            mockMvc.perform(get("/admin/members/{id}/sanctions", member.id).with(authentication(admin())))
                .andExpect(status().isOk)
                .andExpect(content().string(containsString(badge)))
        }
    }

    @Test
    @DisplayName("카카오 로그인 진입은 인가 URL로 리다이렉트된다")
    fun oauthAuthorizeRedirect() {
        mockMvc.perform(get("/admin/oauth/kakao")).andExpect(status().is3xxRedirection)
    }

    @Test
    @DisplayName("ADMIN 회원 카카오 콜백은 세션 설정 후 대시보드로 이동한다")
    fun oauthCallbackAdmin() {
        val member = memberRepository.save(MemberFixture.create(role = MemberRole.ADMIN).apply { activate() })
        socialAccountRepository.save(
            SocialAccount.create(memberId = member.id, provider = SocialProvider.KAKAO, providerUserId = "12345"),
        )

        mockMvc.perform(get("/admin/oauth/kakao/callback").param("code", "test-code"))
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin"))
    }

    @Test
    @DisplayName("미등록 회원 카카오 콜백은 로그인 에러로 이동한다")
    fun oauthCallbackDenied() {
        mockMvc.perform(get("/admin/oauth/kakao/callback").param("code", "test-code"))
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/login?error"))
    }

    @Test
    @DisplayName("로컬 개발 로그인은 세션 설정 후 대시보드로 이동한다")
    fun devLoginRedirect() {
        mockMvc.perform(get("/admin/oauth/dev"))
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin"))
    }

    @Test
    @DisplayName("로컬 개발 로그인 세션으로 어드민 페이지에 접근할 수 있다")
    fun devLoginSessionGrantsAccess() {
        val session = mockMvc.perform(get("/admin/oauth/dev"))
            .andReturn().request.session as MockHttpSession

        mockMvc.perform(get("/admin").session(session)).andExpect(status().isOk)
    }

    @Test
    @DisplayName("local 프로파일에서 로그인 페이지에 로컬 개발 로그인 버튼이 노출된다")
    fun loginPageShowsDevLoginButton() {
        mockMvc.perform(get("/admin/login"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("로컬 개발 로그인")))
    }

    @Test
    @DisplayName("로그인 페이지 에러/로그아웃 메시지 분기")
    fun loginPageMessages() {
        mockMvc.perform(get("/admin/login").param("error", "")).andExpect(status().isOk)
        mockMvc.perform(get("/admin/login").param("logout", "")).andExpect(status().isOk)
    }

    @Test
    @DisplayName("퀴즈셋 수정 폼은 저장된 주차(월요일)를 ISO 날짜로 렌더링한다")
    fun editFormRendersStoredWeek() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())

        mockMvc.perform(get("/admin/quiz-sets/{id}/edit", quizSet.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("name=\"weekStartedOn\" value=\"2026-04-06\"")))
    }

    @Test
    @DisplayName("수정 폼이 문항·선택지를 함께 저장하고 좌우 순서가 뒤바뀐다")
    fun quizUpdateAndRegenerate() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create())
        val id = quizSet.id
        val quiz = quizRepository.save(QuizFixture.create(quizSetId = id, displayOrder = 1))
        val first = quizChoiceRepository.save(QuizChoiceFixture.create(quizId = quiz.id, content = "A", displayOrder = 1))
        val second = quizChoiceRepository.save(QuizChoiceFixture.create(quizId = quiz.id, content = "B", displayOrder = 2))

        mockMvc.perform(get("/admin/quiz-sets/{id}/edit", id).with(authentication(admin())))
            .andExpect(status().isOk)
        mockMvc.perform(
            post("/admin/quiz-sets/{id}", id).with(authentication(admin())).with(csrf())
                .param("category", "수정").param("title", "수정 제목").param("description", "d")
                .param("weekStartedOn", "2026-06-15")
                .param("matchingType", "ONE_TO_ONE").param("isActive", "false")
                .param("quizzes[0].id", quiz.id.toString())
                .param("quizzes[0].question", "수정된 질문")
                .param("quizzes[0].choices[0].id", second.id.toString())
                .param("quizzes[0].choices[0].content", "B")
                .param("quizzes[0].choices[1].id", first.id.toString())
                .param("quizzes[0].choices[1].content", "A로 수정"),
        ).andExpect(status().is3xxRedirection)

        quizRepository.findByQuizSetIdOrderByDisplayOrderAsc(id).first().question shouldBe "수정된 질문"
        quizChoiceRepository.findByQuizIdOrderByDisplayOrderAsc(quiz.id)
            .map { it.id to it.content } shouldBe listOf(second.id to "B", first.id to "A로 수정")

        mockMvc.perform(post("/admin/matching/quiz-sets/{id}/regenerate", id).with(authentication(admin())).with(csrf()))
            .andExpect(status().is3xxRedirection)
            .andExpect(flash().attributeExists("message", "regeneration", "candidateCounts"))
            .andExpect(flash().attributeCount(3))
    }

    @Test
    @DisplayName("매칭 화면은 재생성 결과 flash 가 있으면 매칭 대상·행 수·후보 수·매칭 표를 그린다")
    fun matchingPageRendersRegenerationSummary() {
        val summary = CandidateGenerationSummary(
            quizSetId = 7L,
            matchingType = MatchingType.ONE_TO_ONE,
            participantCount = 3,
            rowCounts = CandidateRowCounts(deletedCount = 4, savedCount = 2),
            matches = listOf(ScoredMatch.duo(12L, 5L, MatchScore(score = 100.0, matchedQuestionCount = 2, totalQuestionCount = 2))),
        )

        mockMvc.perform(
            get("/admin/matching").with(authentication(admin()))
                .flashAttr("regeneration", summary)
                .flashAttr("candidateCounts", OneToOneCandidateCounts.of(summary).shouldNotBeNull()),
        )
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("다시 만든 결과")))
            .andExpect(content().string(containsString("후보 0명인 회원 <b>1</b>명")))
            .andExpect(content().string(containsString("<span class=\"badge cat\">1:1</span>")))
            .andExpect(content().string(containsString("매칭 대상 <b>3</b>명")))
            .andExpect(content().string(containsString("5, 12")))
            .andExpect(content().string(containsString("2 / 2")))
            .andExpect(content().string(containsString("/admin/quiz-sets/7/participants")))
    }

    @Test
    @DisplayName("응답이 시작된 그룹 퀴즈셋의 매칭 재생성은 성공 메시지 대신 실패 메시지를 남긴다")
    fun regenerateRejectedWhenGroupAlreadyResponded() {
        val quizSet = quizSetRepository.save(QuizSetFixture.create(matchingType = MatchingType.GROUP))
        groupMatchRepository.save(GroupMatchFixture.create(quizSetId = quizSet.id, acceptedCount = 3))

        mockMvc.perform(post("/admin/matching/quiz-sets/{id}/regenerate", quizSet.id).with(authentication(admin())).with(csrf()))
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/matching"))
            .andExpect(flash().attribute("error", containsString("그룹 초대에 수락·거절(자동 참여 포함)한 회원이 있어")))
            .andExpect(flash().attribute("error", containsString("퀴즈셋 상세의 QA 도구에서 [매칭 기록 초기화]를 한 뒤 다시 만드세요.")))
            .andExpect(flash().attribute("message", null))
    }

    @Test
    @DisplayName("신고 목록은 상태마다 건수를 보이고, 상세는 결정을 비운 채로 렌더링된다")
    fun reportPages() {
        val reporter = memberRepository.save(MemberFixture.create(nickname = "신고자", status = MemberStatus.ACTIVE))
        val reported = memberRepository.save(MemberFixture.create(nickname = "피신고자", status = MemberStatus.ACTIVE))
        val report = memberReportRepository.save(
            MemberReportFixture.create(reporterId = reporter.id, reportedMemberId = reported.id),
        )

        mockMvc.perform(get("/admin/reports").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString(">검토 대기 1</a>")))
        mockMvc.perform(get("/admin/reports/{id}", report.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("<span class=\"badge neutral\">정상</span>")))
            .andExpect(content().string(containsString("이번이 1차 제재")))
            .andExpect(content().string(not(containsString(">ACTIVE<"))))
            .andExpect(content().string(containsString("<option value=\"\" selected disabled>결정을 고르세요</option>")))
    }

    @Test
    @DisplayName("피신고자 회원 행이 지워졌으면 신고 상세에 탈퇴 배지를 보여 준다")
    fun reportDetailDeletedReportedMember() {
        val reporter = memberRepository.save(MemberFixture.create(nickname = "신고자3", status = MemberStatus.ACTIVE))
        val report = memberReportRepository.save(
            MemberReportFixture.create(reporterId = reporter.id, reportedMemberId = 99999L),
        )

        mockMvc.perform(get("/admin/reports/{id}", report.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("<span class=\"badge neutral\">탈퇴</span>")))
    }

    @Test
    @DisplayName("댓글 신고 상세는 신고 시점 원문을 보여 주고 댓글을 가렸다가 풀 수 있다")
    fun reportDetailQuizComment() {
        val reporter = memberRepository.save(MemberFixture.create(nickname = "댓글신고자", status = MemberStatus.ACTIVE))
        val author = memberRepository.save(MemberFixture.create(nickname = "댓글작성자", status = MemberStatus.ACTIVE))
        val comment = quizCommentRepository.save(QuizCommentFixture.create(memberId = author.id, content = "신고된 원문"))
        val report = memberReportRepository.save(
            MemberReportFixture.create(
                reporterId = reporter.id,
                reportedMemberId = author.id,
                source = MemberReportSource.QUIZ_COMMENT,
                reportedComment = ReportedQuizComment(comment.id, comment.content),
            ),
        )

        mockMvc.perform(get("/admin/reports").with(authentication(admin())))
            .andExpect(content().string(containsString("<span class=\"badge quiz\">댓글 신고</span>")))
        mockMvc.perform(get("/admin/reports/{id}", report.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("신고된 원문")))
            .andExpect(content().string(containsString("보이는 중")))

        mockMvc.perform(
            post("/admin/reports/{id}/comment-visibility", report.id)
                .with(authentication(admin())).with(csrf())
                .param("hidden", "true"),
        )
            .andExpect(redirectedUrl("/admin/reports/" + report.id))
            .andExpect(flash().attribute("message", "댓글을 가렸습니다."))
        quizCommentRepository.findById(comment.id).get().status shouldBe QuizCommentStatus.HIDDEN
        mockMvc.perform(get("/admin/reports/{id}", report.id).with(authentication(admin())))
            .andExpect(content().string(containsString("댓글 다시 보이기")))
    }

    @Test
    @DisplayName("댓글 신고 상세에서 댓글을 지우면 원문은 신고에 남고 댓글은 삭제된 댓글이 되며, 다시 지우면 오류를 안내한다")
    fun deleteReportedQuizComment() {
        val reporter = memberRepository.save(MemberFixture.create(nickname = "댓글신고자2", status = MemberStatus.ACTIVE))
        val author = memberRepository.save(MemberFixture.create(nickname = "댓글작성자2", status = MemberStatus.ACTIVE))
        val comment = quizCommentRepository.save(QuizCommentFixture.create(memberId = author.id, content = "지울 원문"))
        val report = memberReportRepository.save(
            MemberReportFixture.create(
                reporterId = reporter.id,
                reportedMemberId = author.id,
                source = MemberReportSource.QUIZ_COMMENT,
                reportedComment = ReportedQuizComment(comment.id, comment.content),
            ),
        )

        mockMvc.perform(post("/admin/reports/{id}/comment-deletion", report.id).with(authentication(admin())).with(csrf()))
            .andExpect(redirectedUrl("/admin/reports/" + report.id))
            .andExpect(flash().attribute("message", "신고 #${report.id} 의 댓글을 지웠습니다."))

        quizCommentRepository.findById(comment.id).get().status shouldBe QuizCommentStatus.DELETED
        mockMvc.perform(get("/admin/reports/{id}", report.id).with(authentication(admin())))
            .andExpect(content().string(containsString("지울 원문")))
            .andExpect(content().string(containsString("지워짐")))
            .andExpect(content().string(not(containsString("댓글 지우기"))))
        mockMvc.perform(post("/admin/reports/{id}/comment-deletion", report.id).with(authentication(admin())).with(csrf()))
            .andExpect(flash().attribute("error", "이미 지워진 댓글입니다: #${comment.id}"))
    }

    @Test
    @DisplayName("댓글 신고가 아닌 신고에 댓글 가리기를 보내면 오류를 안내한다")
    fun changeCommentVisibilityOnMemberReport() {
        val reporter = memberRepository.save(MemberFixture.create(nickname = "신고자5", status = MemberStatus.ACTIVE))
        val reported = memberRepository.save(MemberFixture.create(nickname = "피신고자5", status = MemberStatus.ACTIVE))
        val report = memberReportRepository.save(MemberReportFixture.create(reporterId = reporter.id, reportedMemberId = reported.id))

        mockMvc.perform(
            post("/admin/reports/{id}/comment-visibility", report.id)
                .with(authentication(admin())).with(csrf())
                .param("hidden", "true"),
        )
            .andExpect(flash().attribute("error", "댓글 신고가 아닙니다: #${report.id}"))
    }

    @Test
    @DisplayName("신고 검토 처리 후 상세로 리다이렉트된다")
    fun reviewReport() {
        val reporter = memberRepository.save(MemberFixture.create(nickname = "신고자2", status = MemberStatus.ACTIVE))
        val reported = memberRepository.save(MemberFixture.create(nickname = "피신고자2", status = MemberStatus.ACTIVE))
        val report = memberReportRepository.save(
            MemberReportFixture.create(reporterId = reporter.id, reportedMemberId = reported.id),
        )

        mockMvc.perform(
            post("/admin/reports/{id}/action", report.id)
                .with(authentication(admin())).with(csrf())
                .param("decision", "REJECT").param("reviewNote", "근거 부족"),
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/reports/" + report.id))
            .andExpect(flash().attribute("message", "신고 #${report.id} 처리를 마쳤습니다: 기각"))
    }

    @Test
    @DisplayName("허위 신고로 기각하면 신고자를 따로 제재하라는 안내가 flash 와 신고 상세에 남는다")
    fun reviewReportAsFalseReport() {
        val reporter = memberRepository.save(MemberFixture.create(nickname = "허위신고자", status = MemberStatus.ACTIVE))
        val reported = memberRepository.save(MemberFixture.create(nickname = "피신고자4", status = MemberStatus.ACTIVE))
        val report = memberReportRepository.save(
            MemberReportFixture.create(reporterId = reporter.id, reportedMemberId = reported.id),
        )

        mockMvc.perform(
            post("/admin/reports/{id}/action", report.id)
                .with(authentication(admin())).with(csrf())
                .param("decision", "REJECT_ABUSIVE"),
        )
            .andExpect(flash().attribute("message", "신고 #${report.id} 처리를 마쳤습니다: 허위 신고로 기각. 신고자는 '제재 관리'에서 따로 제재하세요."))

        mockMvc.perform(get("/admin/reports/{id}", report.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("허위 신고로 기각한 신고입니다.")))
            .andExpect(content().string(not(containsString("차 제재</span>"))))
    }

    @Test
    @DisplayName("회원 제재 관리 페이지는 회원 관리로 돌아가는 링크와 알림이 가지 않는다는 확인을 보이고, 직권 제재가 적용된다")
    fun memberSanctions() {
        val member = memberRepository.save(MemberFixture.create(nickname = "제재대상", status = MemberStatus.ACTIVE))

        mockMvc.perform(get("/admin/members/{id}/sanctions", member.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("href=\"/admin/members?q=%23${member.id}\"")))
            .andExpect(content().string(containsString("회원에게 알림은 가지 않습니다")))
            .andExpect(content().string(containsString("data-nickname=\"제재대상 #${member.id}\"")))
            .andExpect(content().string(stringContainsInOrder("aria-label=\"회원 화면\"", "평가·신고", "aria-current=\"page\"", "제재 관리")))

        mockMvc.perform(
            post("/admin/members/{id}/sanctions", member.id)
                .with(authentication(admin())).with(csrf())
                .param("level", "SUSPENSION").param("origin", "MANUAL").param("note", "직권"),
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/members/" + member.id + "/sanctions"))
            .andExpect(flash().attribute("message", "제재를 적용했습니다: 2주 이용 정지"))

        mockMvc.perform(get("/admin/members/{id}/sanctions", member.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("<span class=\"badge danger\">이용 정지</span>")))
            .andExpect(content().string(containsString("누적 제재 <strong>1</strong>건")))
    }

    @Test
    @DisplayName("애플 로그인 진입은 인가 URL로 리다이렉트된다")
    fun appleOauthAuthorizeRedirect() {
        mockMvc.perform(get("/admin/oauth/apple")).andExpect(status().is3xxRedirection)
    }

    @Test
    @DisplayName("ADMIN 회원 애플 콜백은 세션 설정 후 대시보드로 이동한다")
    fun appleCallbackAdmin() {
        val member = memberRepository.save(MemberFixture.create(role = MemberRole.ADMIN).apply { activate() })
        socialAccountRepository.save(
            SocialAccount.create(
                memberId = member.id,
                provider = SocialProvider.APPLE,
                providerUserId = AppleNativeFakeAuthenticator.FAKE_SUBJECT,
            ),
        )

        val result = mockMvc.perform(
            post("/admin/oauth/apple/callback")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("id_token", "fake-id-token"),
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin"))
            .andReturn()

        // 콜백이 심은 세션만으로 어드민 페이지에 들어갈 수 있어야 한다.
        val session = result.request.session as MockHttpSession
        mockMvc.perform(get("/admin").session(session)).andExpect(status().isOk)
    }

    @Test
    @DisplayName("애플 콜백은 CSRF 토큰 없이도 처리된다 — 애플이 보내는 크로스사이트 폼 POST다")
    fun appleCallbackSkipsCsrf() {
        // .with(csrf()) 없이 호출한다. CSRF 예외가 풀리면 403 이 되어 이 테스트가 깨진다.
        mockMvc.perform(
            post("/admin/oauth/apple/callback")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("id_token", "fake-id-token"),
        ).andExpect(status().is3xxRedirection)
    }

    @Test
    @DisplayName("애플로 연결된 회원이 없으면 로그인 에러로 이동한다")
    fun appleCallbackDenied() {
        mockMvc.perform(
            post("/admin/oauth/apple/callback")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("id_token", "fake-id-token"),
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/login?error"))
    }

    @Test
    @DisplayName("ADMIN이 아닌 애플 회원은 로그인 에러로 이동한다")
    fun appleCallbackNonAdmin() {
        val member = memberRepository.save(MemberFixture.create(role = MemberRole.USER).apply { activate() })
        socialAccountRepository.save(
            SocialAccount.create(
                memberId = member.id,
                provider = SocialProvider.APPLE,
                providerUserId = AppleNativeFakeAuthenticator.FAKE_SUBJECT,
            ),
        )

        mockMvc.perform(
            post("/admin/oauth/apple/callback")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("id_token", "fake-id-token"),
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/login?error"))
    }

    @Test
    @DisplayName("로그인 페이지에 애플 로그인 버튼이 노출된다")
    fun loginPageShowsAppleButton() {
        mockMvc.perform(get("/admin/login"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("Apple로 로그인")))
    }

    @Test
    @DisplayName("의견 목록·상세 페이지가 렌더링되고 유형으로 거를 수 있다")
    fun feedbackPages() {
        val member = memberRepository.save(MemberFixture.create(nickname = "제보자", status = MemberStatus.ACTIVE))
        val bug = feedbackRepository.save(
            FeedbackFixture.create(memberId = member.id, type = FeedbackType.BUG, content = "사진이 회색으로 보여요"),
        )
        feedbackRepository.save(
            FeedbackFixture.create(memberId = member.id, type = FeedbackType.SUGGESTION, content = "다크 모드 주세요"),
        )

        mockMvc.perform(get("/admin/feedbacks").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("사진이 회색으로 보여요")))
            .andExpect(content().string(containsString("다크 모드 주세요")))
        mockMvc.perform(get("/admin/feedbacks").param("type", "BUG").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("사진이 회색으로 보여요")))
            .andExpect(content().string(not(containsString("다크 모드 주세요"))))
        mockMvc.perform(get("/admin/feedbacks/{id}", bug.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("/admin/members?q=%23${member.id}")))
            .andExpect(content().string(containsString("처리 완료</button>")))
    }

    @Test
    @DisplayName("의견을 처리 완료하면 상세로 돌아가 처리자를 보여 주고, 다시 처리하면 안내한다")
    fun completeFeedback() {
        val member = memberRepository.save(MemberFixture.create(nickname = "제보자2", status = MemberStatus.ACTIVE))
        val feedback = feedbackRepository.save(FeedbackFixture.create(memberId = member.id))

        mockMvc.perform(
            post("/admin/feedbacks/{id}/complete", feedback.id)
                .with(authentication(admin())).with(csrf()),
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/feedbacks/" + feedback.id))
            .andExpect(flash().attribute("message", "의견 #${feedback.id} 를 처리 완료했습니다."))

        mockMvc.perform(get("/admin/feedbacks/{id}", feedback.id).with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("처리 결과")))
            .andExpect(content().string(not(containsString("처리 완료</button>"))))

        mockMvc.perform(
            post("/admin/feedbacks/{id}/complete", feedback.id)
                .with(authentication(admin())).with(csrf()),
        )
            .andExpect(flash().attribute("error", "이미 처리 완료한 의견입니다."))
    }

    @Test
    @DisplayName("화면은 건수만 보여 주고 이메일은 보여 주지 않는다")
    fun summaryPage() {
        launchNotificationRequestRepository.save(LaunchNotificationRequestFixture.create(email = "shown-nowhere@example.com"))

        mockMvc.perform(get("/admin/launch-notifications").with(authentication(admin())))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("1건")))
            .andExpect(content().string(containsString("CSV 내려받기")))
            .andExpect(content().string(not(containsString("shown-nowhere@example.com"))))
    }

    @Test
    @DisplayName("미발송 신청을 CSV 첨부 파일로 내려받는다")
    fun exportCsv() {
        val saved = launchNotificationRequestRepository.save(LaunchNotificationRequestFixture.create(email = "a@example.com"))

        mockMvc.perform(
            get("/admin/launch-notifications/export")
                .param("platform", "ANDROID").param("upToId", saved.id.toString())
                .with(authentication(admin())),
        )
            .andExpect(status().isOk)
            .andExpect(header().string("Content-Disposition", containsString("attachment")))
            .andExpect(content().string(containsString("a@example.com")))
    }

    @Test
    @DisplayName("발송 완료하면 요약으로 돌아가 처리 건수를 알려 준다")
    fun markNotified() {
        val saved = launchNotificationRequestRepository.save(LaunchNotificationRequestFixture.create(email = "a@example.com"))

        mockMvc.perform(
            post("/admin/launch-notifications/mark-notified")
                .param("platform", "ANDROID").param("upToId", saved.id.toString())
                .with(authentication(admin())).with(csrf()),
        )
            .andExpect(status().is3xxRedirection)
            .andExpect(redirectedUrl("/admin/launch-notifications?platform=ANDROID"))
            .andExpect(flash().attribute("message", "1건을 발송 완료로 처리했습니다."))

        // 테스트가 트랜잭션 안이라 findById 는 벌크 UPDATE 전 캐시를 돌려준다. 쿼리로 DB를 직접 본다.
        launchNotificationRequestRepository.countByPlatformAndNotifiedAtIsNull(LaunchPlatform.ANDROID) shouldBe 0
    }

    companion object {
        // 저장한 회원 id 와 겹치면 회원 관리 표에서 본인 행으로 잡힌다.
        private const val ADMIN_MEMBER_ID = 999_999L
    }
}
