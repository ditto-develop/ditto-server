package com.ditto.api.quizcomment

import com.ditto.api.intronote.dto.IntroNoteResponse
import com.ditto.api.intronote.dto.IntroNotesResponse
import com.ditto.api.quizcomment.controller.QuizCommentController
import com.ditto.api.quizcomment.dto.CreateQuizCommentRequest
import com.ditto.api.quizcomment.dto.QuizCommentAuthorProfileResponse
import com.ditto.api.quizcomment.dto.QuizCommentAuthorResponse
import com.ditto.api.quizcomment.dto.QuizCommentChoiceResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactionCountResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactorResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactorGroupResponse
import com.ditto.api.quizcomment.dto.QuizCommentResponse
import com.ditto.api.quizcomment.dto.QuizCommentSummariesResponse
import com.ditto.api.quizcomment.dto.QuizCommentSummaryResponse
import com.ditto.api.quizcomment.dto.QuizCommentsResponse
import com.ditto.api.quizcomment.facade.QuizCommentFacade
import com.ditto.api.quizcomment.notification.QuizCommentReplyNotifier
import com.ditto.api.quizcomment.service.QuizCommentAuthorProfileService
import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import com.ditto.api.quizcomment.service.QuizCommentReactionService
import com.ditto.api.quizcomment.service.QuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentWriteResult
import com.ditto.api.support.ControllerUnitTest
import com.ditto.api.system.ServerTimeProvider
import com.ditto.api.user.dto.PublicProfileResponse
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType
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
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.delete
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.put
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.restdocs.payload.FieldDescriptor
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName as queryParameterWithName
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

class QuizCommentControllerTest : ControllerUnitTest() {

    private val quizCommentService: QuizCommentService = mockk()
    private val quizCommentReactionService: QuizCommentReactionService = mockk()
    private val quizCommentAuthorProfileService: QuizCommentAuthorProfileService = mockk()
    private val quizCommentReplyNotifier: QuizCommentReplyNotifier = mockk(relaxed = true)
    private val serverTimeProvider: ServerTimeProvider = mockk {
        every { now() } returns LocalDateTime.of(2026, 12, 26, 20, 0)
    }

    override val controller = QuizCommentController(
        quizCommentService,
        quizCommentReactionService,
        quizCommentAuthorProfileService,
        QuizCommentFacade(quizCommentService, quizCommentReactionService, mockk(), quizCommentReplyNotifier),
        serverTimeProvider,
    )

    private val reactions = listOf(
        QuizCommentReactionCountResponse(type = "ME_TOO", emoji = "🙌", label = "나도요", count = 3, reactedByMe = true),
        QuizCommentReactionCountResponse(type = "FUNNY", emoji = "😂", label = "웃겨요", count = 1, reactedByMe = false),
    )

    private fun comment(
        commentId: Long,
        parentCommentId: Long? = null,
        status: QuizCommentDisplayStatus = QuizCommentDisplayStatus.NORMAL,
        replies: List<QuizCommentResponse> = emptyList(),
        reactions: List<QuizCommentReactionCountResponse> = emptyList(),
    ): QuizCommentResponse {
        val shown = status == QuizCommentDisplayStatus.NORMAL
        return QuizCommentResponse(
            commentId = commentId,
            parentCommentId = parentCommentId,
            status = status,
            content = "아무도 나를 찾지 않는 시간이라 좋아요".takeIf { shown },
            author = QuizCommentAuthorResponse(memberId = 7L, nickname = "바다곰", profileImageUrl = "caricature/7.png").takeIf { shown },
            authorChoice = QuizCommentChoiceResponse(choiceId = 201L, content = "혼자 쉰다").takeIf { shown },
            isMine = false,
            createdAt = LocalDateTime.of(2026, 12, 24, 21, 30),
            reactions = reactions,
            replies = replies,
        )
    }

    @Test
    @DisplayName("결과 화면의 문항별 댓글 수와 공감 요약을 조회한다")
    fun getSummaries() {
        every { quizCommentService.getSummaries(any(), 42L, any()) } returns QuizCommentSummariesResponse(
            listOf(
                QuizCommentSummaryResponse(
                    quizId = 101L,
                    commentCount = 12,
                    reactions = listOf(
                        QuizCommentReactionCountResponse("ME_TOO", "🙌", "나도요", 5, reactedByMe = true),
                        QuizCommentReactionCountResponse("FUNNY", "😂", "웃겨요", 2, reactedByMe = false),
                    ),
                    reactionCount = 7,
                ),
                QuizCommentSummaryResponse(quizId = 102L, commentCount = 0, reactions = emptyList(), reactionCount = 0),
            ),
        )

        mockMvc.perform(get("/api/v1/quiz-history/{quizSetId}/comment-summaries", 42L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.summaries[0].commentCount").value(12))
            .andDo(
                document(
                    "quiz-comment-summaries",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("문항별 댓글 수와 공감")
                            .description(
                                "결과가 공개된(마감 뒤 첫 자정) 회차를 끝까지 푼 사람만 볼 수 있습니다. 공개 전이면 8401, 끝까지 풀지 않았으면 8402. " +
                                    "답글까지 세고, 지운·가린 댓글과 차단 관계인 사람의 댓글은 뺍니다. 퀴즈셋의 모든 문항을 화면 순서로 줍니다. " +
                                    "공감은 보이는 첫 댓글에 눌린 것만, 차단 관계인 사람이 누른 것은 빼고 셉니다.",
                            )
                            .pathParameters(parameterWithName("quizSetId").description("퀴즈셋 ID"))
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.summaries[].quizId").description("문항 ID"),
                                fieldWithPath("data.summaries[].commentCount").description("보이는 댓글·답글 수"),
                                fieldWithPath("data.summaries[].reactions").description("한 번 이상 눌린 공감 종류, 화면 순서. 댓글이 없으면 빈 목록"),
                                *reactionFields("data.summaries[].reactions[]."),
                                fieldWithPath("data.summaries[].reactionCount").description("공감 합계"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("문항 하나의 댓글 목록을 조회한다")
    fun getComments() {
        val deletedWithReply = comment(
            commentId = 501L,
            status = QuizCommentDisplayStatus.DELETED,
            replies = listOf(comment(commentId = 503L, parentCommentId = 501L)),
        )
        every { quizCommentService.getComments(any(), 42L, 101L, any(), any()) } returns QuizCommentsResponse(
            comments = listOf(
                comment(commentId = 510L, reactions = reactions, replies = listOf(comment(commentId = 511L, parentCommentId = 510L))),
                deletedWithReply,
            ),
            commentCount = 3,
            nextCursor = 501L,
        )

        mockMvc.perform(
            get("/api/v1/quiz-history/{quizSetId}/quizzes/{quizId}/comments", 42L, 101L)
                .param("cursor", "600")
                .param("size", "20"),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.comments[1].status").value("DELETED"))
            .andDo(
                document(
                    "quiz-comment-list",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("문항 댓글 목록")
                            .description(
                                "첫 댓글은 최신순, 답글은 등록순이며 한 페이지의 첫 댓글에 달린 답글은 모두 펼쳐 줍니다. " +
                                    "status 가 NORMAL 이 아니면 content·author 가 null 이고 화면은 자리 문구를 그립니다 " +
                                    "(DELETED: 삭제된 댓글이에요, HIDDEN: 운영 정책에 따라 가려진 댓글이에요, UNAVAILABLE: 볼 수 없는 댓글이에요). " +
                                    "지웠거나 차단 관계인 첫 댓글은 보이는 답글이 있을 때만 자리로 남고, 가린 댓글은 쓴 사람에게만 보입니다.",
                            )
                            .pathParameters(
                                parameterWithName("quizSetId").description("퀴즈셋 ID"),
                                parameterWithName("quizId").description("문항 ID"),
                            )
                            .queryParameters(
                                queryParameterWithName("cursor").description("이전 페이지의 nextCursor. 첫 페이지는 생략").optional(),
                                queryParameterWithName("size").description("첫 댓글 수 (기본 20, 최대 50)").optional(),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.commentCount").description("이 문항의 보이는 댓글·답글 수"),
                                fieldWithPath("data.nextCursor").description("다음 페이지 커서. 마지막 페이지면 null").optional(),
                                *commentFields("data.comments[].", withThread = true),
                                *commentFields("data.comments[].replies[].", withThread = false),
                                fieldWithPath("data.comments[].replies[].replies").description("답글은 늘 빈 목록"),
                                fieldWithPath("data.comments[].replies[].reactions").description("답글은 늘 빈 목록"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("댓글이나 답글을 단다")
    fun write() {
        val request = CreateQuizCommentRequest(content = "저도 바다요", parentCommentId = 510L, requestId = "7d2c1f0e-reply-1")
        every { quizCommentService.write(any(), any(), request, any()) } returns QuizCommentWriteResult(
            response = comment(commentId = 512L, parentCommentId = 510L).copy(isMine = true),
            newReplyId = 512L,
        )

        mockMvc.perform(
            post("/api/v1/quiz-history/{quizSetId}/quizzes/{quizId}/comments", 42L, 101L)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.commentId").value(512))
            .andDo(
                document(
                    "quiz-comment-create",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("댓글·답글 작성")
                            .description(
                                "1~100자, 줄바꿈 불가, 1분에 3개까지(넘으면 8405). 답글에는 답글을 달 수 없고(8406), " +
                                    "지웠거나 가린 댓글에는 8404, 차단 관계인 사람의 댓글에는 8407. " +
                                    "같은 requestId 로 다시 보내면 새로 만들지 않고 처음 만든 댓글을 돌려줍니다. " +
                                    "답글이면 첫 댓글 작성자와 앞서 답글 단 사람에게 알림이 갑니다(21:00~09:00 은 알림함에만 남고 09:00 에 푸시).",
                            )
                            .pathParameters(
                                parameterWithName("quizSetId").description("퀴즈셋 ID"),
                                parameterWithName("quizId").description("문항 ID"),
                            )
                            .requestFields(
                                fieldWithPath("content").description("내용 (1~100자, 줄바꿈 불가)"),
                                fieldWithPath("parentCommentId").description("답글을 달 첫 댓글 ID. 댓글이면 생략").optional(),
                                fieldWithPath("requestId").description("중복 등록을 막는 앱 요청 키 (최대 64자). 등록 시도마다 새로 만든다").optional(),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                *commentFields("data.", withThread = false),
                                fieldWithPath("data.replies").description("늘 빈 목록"),
                                fieldWithPath("data.reactions").description("늘 빈 목록"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )

        verify { quizCommentReplyNotifier.notifyReply(512L, any()) }
    }

    @Test
    @DisplayName("내 댓글을 지운다")
    fun deleteComment() {
        every { quizCommentService.delete(any(), 510L) } just runs

        mockMvc.perform(delete("/api/v1/quiz-comments/{commentId}", 510L))
            .andExpect(status().isOk)
            .andDo(
                document(
                    "quiz-comment-delete",
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("댓글 삭제")
                            .description("작성자만 지울 수 있습니다(아니면 403). 답글이 달린 첫 댓글은 '삭제된 댓글이에요' 자리로 남습니다.")
                            .pathParameters(parameterWithName("commentId").description("댓글 ID"))
                            .responseFields(*emptyResponseFields())
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("댓글에 공감을 누른다")
    fun react() {
        every { quizCommentReactionService.react(any(), 510L, QuizCommentReactionType.ME_TOO, any()) } returns reactions

        mockMvc.perform(put("/api/v1/quiz-comments/{commentId}/reactions/{type}", 510L, "ME_TOO"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data[0].reactedByMe").value(true))
            .andDo(document("quiz-comment-react", preprocessResponse(prettyPrint()), reactionResource("공감 누르기", "이미 눌렀으면 그대로 둡니다.")))
    }

    @Test
    @DisplayName("댓글 공감을 취소한다")
    fun unreact() {
        every { quizCommentReactionService.unreact(any(), 510L, QuizCommentReactionType.FUNNY, any()) } returns reactions.take(1)

        mockMvc.perform(delete("/api/v1/quiz-comments/{commentId}/reactions/{type}", 510L, "FUNNY"))
            .andExpect(status().isOk)
            .andDo(document("quiz-comment-unreact", preprocessResponse(prettyPrint()), reactionResource("공감 취소", "누르지 않았으면 그대로 둡니다.")))
    }

    @Test
    @DisplayName("댓글에 공감을 누른 사람을 종류별로 조회한다")
    fun getReactors() {
        every { quizCommentReactionService.getReactors(any(), 510L, any()) } returns listOf(
            QuizCommentReactorGroupResponse(
                type = "ME_TOO",
                emoji = "🙌",
                label = "나도요",
                reactors = listOf(
                    QuizCommentReactorResponse(nickname = "바다곰", profileImageUrl = "caricature/7.png", isMe = false),
                    QuizCommentReactorResponse(nickname = null, profileImageUrl = null, isMe = false),
                ),
            ),
            QuizCommentReactorGroupResponse(
                type = "FUNNY",
                emoji = "😂",
                label = "웃겨요",
                reactors = listOf(QuizCommentReactorResponse(nickname = "구름", profileImageUrl = null, isMe = true)),
            ),
        )

        mockMvc.perform(get("/api/v1/quiz-comments/{commentId}/reactions", 510L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data[0].reactors[0].nickname").value("바다곰"))
            .andExpect(jsonPath("$.data[1].reactors[0].isMe").value(true))
            .andDo(
                document(
                    "quiz-comment-reactors",
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("공감 누른 사람 목록")
                            .description(
                                "공감 칩을 길게 눌렀을 때 보여 줄 목록입니다. 한 번 이상 눌린 종류만 화면 순서로, 종류 안에서는 최근에 누른 순으로 줍니다. " +
                                    "공감 수와 같은 기준이라 보는 사람과 차단 관계인 사람은 빠집니다. 탈퇴 보존 기간 중인 회원은 닉네임·사진 없이 자리만 남습니다. " +
                                    "공개 전이면 8401, 끝까지 풀지 않았으면 8402, 없는 댓글이면 8403, 답글이면 0001, 차단 관계면 8407, 지웠거나 가렸으면 8404.",
                            )
                            .pathParameters(parameterWithName("commentId").description("첫 댓글 ID"))
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data[].type").description("공감 종류 (ME_TOO, FUNNY, TOUCHING, CURIOUS)"),
                                fieldWithPath("data[].emoji").description("이모지"),
                                fieldWithPath("data[].label").description("화면 라벨"),
                                fieldWithPath("data[].reactors[].nickname").description("닉네임. 탈퇴 보존 기간 중인 회원이면 null").optional(),
                                fieldWithPath("data[].reactors[].profileImageUrl").description("프로필 이미지 경로. 없거나 탈퇴 보존 기간 중인 회원이면 null").optional(),
                                fieldWithPath("data[].reactors[].isMe").description("내가 누른 공감인지"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("댓글 작성자 프로필을 조회한다")
    fun getAuthorProfile() {
        every { quizCommentAuthorProfileService.getAuthorProfile(any(), 510L, any()) } returns QuizCommentAuthorProfileResponse(
            profile = PublicProfileResponse(
                userId = 7L,
                nickname = "바다곰",
                gender = "FEMALE",
                age = 27,
                introduction = "산책을 좋아해요",
                profileImageUrl = "caricature/7.png",
                location = "seoul",
                occupation = "office-worker",
                interests = listOf("travel"),
                rating = 4.5,
            ),
            introNotes = IntroNotesResponse(
                answers = listOf(IntroNoteResponse(questionCode = "one-word", question = "나를 한마디로 표현하면?", answer = "산책 러버")),
                completedCount = 1,
            ),
        )

        mockMvc.perform(get("/api/v1/quiz-comments/{commentId}/author-profile", 510L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.profile.nickname").value("바다곰"))
            .andDo(
                document(
                    "quiz-comment-author-profile",
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("QuizComment")
                            .summary("댓글 작성자 프로필")
                            .description(
                                "매칭 후보에게 보이는 만큼(공개 프로필 + 자기소개 미리보기 3문항)을 줍니다. 일치도는 없습니다. 미리보기 문항은 작성자와 회차로 정해져 누가 봐도 같습니다. " +
                                    "그 댓글을 볼 수 있는 사람만, 댓글이 보이는 동안만 엽니다(차단 관계면 8407, 지웠거나 가렸으면 8404).",
                            )
                            .pathParameters(parameterWithName("commentId").description("댓글 ID"))
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.profile.userId").description("작성자 회원 ID"),
                                fieldWithPath("data.profile.nickname").description("닉네임"),
                                fieldWithPath("data.profile.gender").description("성별 (MALE, FEMALE)").optional(),
                                fieldWithPath("data.profile.age").description("나이").optional(),
                                fieldWithPath("data.profile.introduction").description("자기소개 (소개노트 one-word 답변)").optional(),
                                fieldWithPath("data.profile.profileImageUrl").description("프로필 이미지 경로").optional(),
                                fieldWithPath("data.profile.location").description("지역 code").optional(),
                                fieldWithPath("data.profile.occupation").description("직업 code").optional(),
                                fieldWithPath("data.profile.interests[]").description("관심사 code 목록").optional(),
                                fieldWithPath("data.profile.rating").description("받은 평가 평균 (공개 기준 미달이면 null)").optional(),
                                fieldWithPath("data.profile.preferredMinAge").type(JsonFieldType.NUMBER).description("현재 미지원, null").optional(),
                                fieldWithPath("data.profile.preferredMaxAge").type(JsonFieldType.NUMBER).description("현재 미지원, null").optional(),
                                fieldWithPath("data.introNotes.answers[].questionCode").description("질문 code"),
                                fieldWithPath("data.introNotes.answers[].question").description("질문"),
                                fieldWithPath("data.introNotes.answers[].answer").description("답변 (미작성이면 빈 문자열)"),
                                fieldWithPath("data.introNotes.completedCount").description("담긴 답변 중 작성된 수"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    private fun reactionResource(summary: String, description: String) = resource(
        ResourceSnippetParameters.builder()
            .tag("QuizComment")
            .summary(summary)
            .description("$description 첫 댓글에만 누를 수 있습니다. 바뀐 뒤 그 댓글의 공감 수를 줍니다.")
            .pathParameters(
                parameterWithName("commentId").description("첫 댓글 ID"),
                parameterWithName("type").description("공감 종류 (ME_TOO, FUNNY, TOUCHING, CURIOUS)"),
            )
            .responseFields(
                fieldWithPath("success").description("성공 여부"),
                *reactionFields("data[]."),
                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
            )
            .build(),
    )

    private fun commentFields(prefix: String, withThread: Boolean): Array<FieldDescriptor> = arrayOf(
        fieldWithPath("${prefix}commentId").description("댓글 ID"),
        fieldWithPath("${prefix}parentCommentId").description("답글이 달린 첫 댓글 ID. 첫 댓글이면 null").optional(),
        fieldWithPath("${prefix}status").description("보는 사람 기준 상태 (NORMAL, DELETED, HIDDEN, UNAVAILABLE)"),
        fieldWithPath("${prefix}content").description("내용. NORMAL 이 아니면 null").optional(),
        fieldWithPath("${prefix}author").description("작성자. NORMAL 이 아니면 null").optional(),
        fieldWithPath("${prefix}author.memberId").description("작성자 회원 ID").optional(),
        fieldWithPath("${prefix}author.nickname").description("닉네임").optional(),
        fieldWithPath("${prefix}author.profileImageUrl").description("프로필 이미지 경로").optional(),
        fieldWithPath("${prefix}authorChoice").description("작성자가 이 문항에 고른 답. NORMAL 이 아니거나 답이 없으면 null").optional(),
        fieldWithPath("${prefix}authorChoice.choiceId").description("선택지 ID").optional(),
        fieldWithPath("${prefix}authorChoice.content").description("선택지 내용").optional(),
        fieldWithPath("${prefix}isMine").description("내가 쓴 댓글인지"),
        fieldWithPath("${prefix}createdAt").description("작성 시각"),
    ) + if (withThread) threadFields(prefix) else emptyArray()

    private fun threadFields(prefix: String): Array<FieldDescriptor> = arrayOf(
        fieldWithPath("${prefix}reactions").description("한 번 이상 눌린 공감, 화면 순서. 첫 댓글만"),
        *reactionFields("${prefix}reactions[]."),
        fieldWithPath("${prefix}replies").description("보이는 답글, 등록순"),
    )

    private fun reactionFields(prefix: String): Array<FieldDescriptor> = arrayOf(
        fieldWithPath("${prefix}type").description("공감 종류 (ME_TOO, FUNNY, TOUCHING, CURIOUS)"),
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
