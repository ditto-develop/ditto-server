package com.ditto.api.quizcomment

import com.ditto.api.quizcomment.controller.MyQuizCommentController
import com.ditto.api.quizcomment.dto.MyQuizCommentResponse
import com.ditto.api.quizcomment.dto.MyQuizCommentsResponse
import com.ditto.api.quizcomment.dto.QuizCommentNewReactionCountResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactionCountResponse
import com.ditto.api.quizcomment.facade.QuizCommentFacade
import com.ditto.api.quizcomment.service.MyQuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import com.ditto.api.support.ControllerUnitTest
import com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document
import com.epages.restdocs.apispec.ResourceDocumentation.parameterWithName
import com.epages.restdocs.apispec.ResourceDocumentation.resource
import com.epages.restdocs.apispec.ResourceSnippetParameters
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.put
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.restdocs.payload.FieldDescriptor
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName as queryParameterWithName
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

class MyQuizCommentControllerTest : ControllerUnitTest() {

    private val myQuizCommentService: MyQuizCommentService = mockk()

    override val controller = MyQuizCommentController(
        myQuizCommentService,
        QuizCommentFacade(mockk(), mockk(), myQuizCommentService, mockk()),
    )

    @Test
    @DisplayName("내가 쓴 댓글을 조회한다")
    fun getMyComments() {
        every { myQuizCommentService.getMyComments(any(), 0, 20) } returns MyQuizCommentsResponse(
            comments = listOf(
                MyQuizCommentResponse(
                    commentId = 510L,
                    parentCommentId = null,
                    quizSetId = 42L,
                    quizId = 101L,
                    question = "하루 동안 시간이 멈춘다면?",
                    status = QuizCommentDisplayStatus.NORMAL,
                    content = "아무도 나를 찾지 않는 시간이라 좋아요",
                    createdAt = LocalDateTime.of(2026, 12, 24, 21, 30),
                    replyCount = 2,
                    reactions = listOf(QuizCommentReactionCountResponse("ME_TOO", "🙌", "나도요", 3, reactedByMe = false)),
                    newReactionCount = 2,
                ),
                MyQuizCommentResponse(
                    commentId = 498L,
                    parentCommentId = 480L,
                    quizSetId = 41L,
                    quizId = 95L,
                    question = "커튼을 열면 보이는 풍경은?",
                    status = QuizCommentDisplayStatus.HIDDEN,
                    content = null,
                    createdAt = LocalDateTime.of(2026, 12, 18, 10, 0),
                    replyCount = 1,
                    reactions = emptyList(),
                    newReactionCount = 0,
                ),
            ),
            hasNext = false,
        )

        mockMvc.perform(get("/api/v1/users/me/quiz-comments").param("page", "0").param("size", "20"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.comments[0].newReactionCount").value(2))
            .andDo(
                document(
                    "my-quiz-comments",
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("내 댓글 목록")
                            .description(
                                "내가 쓴 댓글과 답글(지운 것 제외). 새 반응이 있는 것을 먼저, 그 안에서는 최근에 쓴 순입니다. " +
                                    "새 반응은 마지막으로 확인한 뒤 그 대화에 다른 사람이 단 답글과 내 첫 댓글에 눌린 공감 수입니다. " +
                                    "가린 내 댓글은 status HIDDEN, content null 입니다.",
                            )
                            .queryParameters(
                                queryParameterWithName("page").description("0부터 (기본 0)").optional(),
                                queryParameterWithName("size").description("페이지 크기 (기본 20, 최대 50)").optional(),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.hasNext").description("다음 페이지가 있는지"),
                                fieldWithPath("data.comments[].commentId").description("댓글 ID"),
                                fieldWithPath("data.comments[].parentCommentId").description("답글이면 첫 댓글 ID").optional(),
                                fieldWithPath("data.comments[].quizSetId").description("퀴즈셋 ID"),
                                fieldWithPath("data.comments[].quizId").description("문항 ID"),
                                fieldWithPath("data.comments[].question").description("문항 질문"),
                                fieldWithPath("data.comments[].status").description("상태 (NORMAL, HIDDEN 등)"),
                                fieldWithPath("data.comments[].content").description("내용. NORMAL 이 아니면 null").optional(),
                                fieldWithPath("data.comments[].createdAt").description("작성 시각"),
                                fieldWithPath("data.comments[].replyCount").description("그 대화의 보이는 답글 수"),
                                fieldWithPath("data.comments[].reactions").description("첫 댓글이면 한 번 이상 눌린 공감, 답글이면 빈 목록"),
                                *reactionFields("data.comments[].reactions[]."),
                                fieldWithPath("data.comments[].newReactionCount").description("그 대화의 새 반응 수. 같은 대화의 내 댓글은 같은 수"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("내 댓글의 새 반응 수를 조회한다")
    fun countNewReactions() {
        every { myQuizCommentService.countNewReactions(any()) } returns QuizCommentNewReactionCountResponse(count = 3)

        mockMvc.perform(get("/api/v1/users/me/quiz-comments/new-reaction-count"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.count").value(3))
            .andDo(
                document(
                    "my-quiz-comments-new-reaction-count",
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("내 댓글 새 반응 수")
                            .description("기록 탭 점 표시용입니다. 1 이상이면 점을 그립니다.")
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.count").description("대화마다 센 새 반응 수의 합"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("내 댓글 화면을 떠날 때 모두 확인 처리한다")
    fun markAllSeen() {
        every { myQuizCommentService.markAllSeen(any()) } just runs

        mockMvc.perform(put("/api/v1/users/me/quiz-comments/seen"))
            .andExpect(status().isOk)
            .andDo(
                document(
                    "my-quiz-comments-seen",
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("내 댓글 모두 확인")
                            .description("내 댓글 화면을 떠날 때 부릅니다. 들어올 때 부르면 새 반응 표시를 보기도 전에 지웁니다.")
                            .responseFields(*emptyResponseFields())
                            .build(),
                    ),
                ),
            )
        verify { myQuizCommentService.markAllSeen(any()) }
    }

    @Test
    @DisplayName("대화 하나를 확인 처리한다")
    fun markSeen() {
        every { myQuizCommentService.markSeen(any(), 510L) } just runs

        mockMvc.perform(put("/api/v1/quiz-comments/{commentId}/seen", 510L))
            .andExpect(status().isOk)
            .andDo(
                document(
                    "quiz-comment-seen",
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("대화 확인")
                            .description(
                                "댓글 화면에서 내가 참여한 대화를 열었을 때 부릅니다. 답글 ID 를 줘도 그 대화의 첫 댓글 기준으로 남깁니다. " +
                                    "참여하지 않은 대화면 403.",
                            )
                            .pathParameters(parameterWithName("commentId").description("댓글 또는 답글 ID"))
                            .responseFields(*emptyResponseFields())
                            .build(),
                    ),
                ),
            )
    }

    private fun reactionFields(prefix: String): Array<FieldDescriptor> = arrayOf(
        fieldWithPath("${prefix}type").description("공감 종류"),
        fieldWithPath("${prefix}emoji").description("이모지"),
        fieldWithPath("${prefix}label").description("화면 라벨"),
        fieldWithPath("${prefix}count").description("누른 사람 수"),
        fieldWithPath("${prefix}reactedByMe").description("내가 눌렀는지"),
    )

    private fun emptyResponseFields(): Array<FieldDescriptor> = arrayOf(
        fieldWithPath("success").description("성공 여부"),
        fieldWithPath("data").description("없음").optional(),
        fieldWithPath("error").description("에러 정보 (성공 시 null)"),
    )
}
