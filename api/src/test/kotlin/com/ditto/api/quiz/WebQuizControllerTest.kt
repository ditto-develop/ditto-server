package com.ditto.api.quiz

import com.ditto.api.support.QuizSeeder
import com.ditto.api.support.RestDocsTest
import com.ditto.api.system.ServerTimeProvider
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizChoiceRepository
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.system.OperationWeek
import com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document
import com.epages.restdocs.apispec.ResourceDocumentation.resource
import com.epages.restdocs.apispec.ResourceSnippetParameters
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class WebQuizControllerTest : RestDocsTest() {

    @Autowired
    private lateinit var quizSetRepository: QuizSetRepository

    @Autowired
    private lateinit var quizRepository: QuizRepository

    @Autowired
    private lateinit var quizChoiceRepository: QuizChoiceRepository

    @Autowired
    private lateinit var quizAnswerRepository: QuizAnswerRepository

    @Autowired
    private lateinit var quizProgressRepository: QuizProgressRepository

    @Autowired
    private lateinit var serverTimeProvider: ServerTimeProvider

    @Test
    @DisplayName("JWT 없이 API Key 만으로 지난주 1:1 퀴즈 문항과 선택 비율을 조회한다")
    fun getCurrent() {
        val seeder = QuizSeeder(quizSetRepository, quizRepository, quizChoiceRepository, quizAnswerRepository, quizProgressRepository)
        val lastWeek = OperationWeek.containing(serverTimeProvider.now().toLocalDate()).minusWeeks(1).startedOn
        val set = seeder.quizSet(weekStartedOn = lastWeek, questions = 2)
        seeder.answer(newMemberId(), set, listOf(1, 1))
        seeder.answer(newMemberId(), set, listOf(1, 2))
        seeder.answer(newMemberId(), set, listOf(2, 2))

        mockMvc.perform(get("/api/v1/web-quiz/current").withApiKey())
            .andExpect(status().isOk)
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.quizSet.quizzes.length()").value(2))
            // 1번 문항: 3명 중 2명이 1번 선택지
            .andExpect(jsonPath("$.data.quizSet.quizzes[0].choices[0].ratio").value(0.6667))
            .andDo(
                document(
                    "web-quiz-current",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Quiz")
                            .summary("비회원 웹 퀴즈 조회")
                            .description(
                                "로그인하지 않은 웹 방문자에게 지난 운영 주(월~일) 1:1 퀴즈 문항과 선택지별 선택 비율을 줍니다. " +
                                    "X-API-Key 만 필요하고 JWT 는 필요 없습니다.\n\n" +
                                    "- 공개 대상은 서버 시각 기준 지난주 퀴즈셋이고 월요일 00:00(KST)에 바뀝니다. 진행 중인 회차는 주지 않습니다.\n" +
                                    "- ratio 는 응답 마감까지 끝까지 푼 사람 기준(앱 기록 탭과 같은 숫자), 0~1 소수 넷째 자리입니다. 문항 안 합이 정확히 1 이 아닐 수 있습니다.\n" +
                                    "- 공개할 퀴즈셋이 없거나 마감까지 끝까지 푼 사람이 없으면 quizSet 이 null 입니다.\n" +
                                    "- 일시 오류도 HTTP 200 이고 success=false 로 옵니다. 다시 시도하면 됩니다.\n" +
                                    "- 응답은 Cache-Control: no-store 입니다.",
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.serverTime").description("서버 시각(KST, yyyy-MM-dd HH:mm:ss). 요일 안내용. dev 에서 어드민 시각을 옮기면 그 시각"),
                                fieldWithPath("data.quizSet").description("공개 퀴즈셋. 공개할 퀴즈셋이 없거나 마감까지 끝까지 푼 사람이 없으면 null").optional(),
                                fieldWithPath("data.quizSet.weekStartedOn").description("회차 주 시작일(월요일)"),
                                fieldWithPath("data.quizSet.quizzes[]").description("문항 목록 (표시 순서)"),
                                fieldWithPath("data.quizSet.quizzes[].id").description("문항 ID"),
                                fieldWithPath("data.quizSet.quizzes[].question").description("문항 문구"),
                                fieldWithPath("data.quizSet.quizzes[].choices[]").description("선택지 목록 (표시 순서)"),
                                fieldWithPath("data.quizSet.quizzes[].choices[].id").description("선택지 ID"),
                                fieldWithPath("data.quizSet.quizzes[].choices[].content").description("선택지 문구"),
                                fieldWithPath("data.quizSet.quizzes[].choices[].ratio").description("선택 비율 0~1 (소수 넷째 자리까지)"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("공개할 셋이 없으면 quizSet 이 null 이다")
    fun getCurrentWhenNothingPublished() {
        mockMvc.perform(get("/api/v1/web-quiz/current").withApiKey())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.serverTime").exists())
            .andExpect(jsonPath("$.data.quizSet").doesNotExist())
    }

    @Test
    @DisplayName("API Key 가 없으면 401 이다")
    fun getCurrentWithoutApiKey() {
        mockMvc.perform(get("/api/v1/web-quiz/current"))
            .andExpect(status().isUnauthorized)
    }

    private fun newMemberId(): Long =
        memberRepository.save(MemberFixture.create(nickname = "웹퀴즈${seq++}", status = MemberStatus.ACTIVE)).id

    private companion object {
        var seq = 0
    }
}
