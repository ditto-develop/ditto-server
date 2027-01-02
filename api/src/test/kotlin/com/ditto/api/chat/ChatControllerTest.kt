package com.ditto.api.chat

import com.ditto.api.chat.controller.ChatController
import com.ditto.api.chat.dto.ChatImageUploadFileRequest
import com.ditto.api.chat.dto.ChatImageUploadUrlResponse
import com.ditto.api.chat.dto.ChatImageUploadUrlsRequest
import com.ditto.api.chat.dto.ChatImageUploadUrlsResponse
import com.ditto.api.chat.dto.ChatLeaveResult
import com.ditto.api.chat.dto.ChatMentionDto
import com.ditto.api.chat.dto.ChatMessageResponse
import com.ditto.api.chat.dto.ChatMessagesResponse
import com.ditto.api.chat.dto.ChatParentMessageResponse
import com.ditto.api.chat.dto.ChatReadEvent
import com.ditto.api.chat.dto.ChatReadRequest
import com.ditto.api.chat.dto.ChatRoomResponse
import com.ditto.api.chat.dto.ChatRoomReviewStatus
import com.ditto.api.chat.service.ChatRoomEndService
import com.ditto.api.chat.service.ChatService
import com.ditto.api.notification.notifier.RematchNotifier
import com.ditto.api.notification.notifier.ReviewRequestNotifier
import com.ditto.api.review.service.EndedChatReviewOpener
import com.ditto.api.support.ControllerUnitTest
import com.ditto.api.system.ServerTimeProvider
import com.ditto.domain.chat.entity.ChatEndReason
import com.ditto.domain.chat.entity.ChatMessageType
import com.ditto.domain.chat.entity.ChatRoomStatus
import com.ditto.domain.chat.entity.ChatRoomType
import com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document
import com.epages.restdocs.apispec.ResourceDocumentation.resource
import com.epages.restdocs.apispec.ResourceSnippetParameters
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.restdocs.request.RequestDocumentation.pathParameters
import org.springframework.restdocs.request.RequestDocumentation.queryParameters
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

class ChatControllerTest : ControllerUnitTest() {

    private val chatService: ChatService = mockk()
    private val chatRoomEndService: ChatRoomEndService = mockk()
    private val messagingTemplate: SimpMessagingTemplate = mockk(relaxed = true)
    private val endedChatReviewOpener: EndedChatReviewOpener = mockk(relaxed = true)
    private val reviewRequestNotifier: ReviewRequestNotifier = mockk(relaxed = true)
    private val rematchNotifier: RematchNotifier = mockk(relaxed = true)
    private val serverNow = LocalDateTime.of(2026, 7, 25, 21, 0)
    private val serverTimeProvider: ServerTimeProvider = mockk { every { now() } returns serverNow }

    override val controller = ChatController(
        chatService,
        chatRoomEndService,
        messagingTemplate,
        endedChatReviewOpener,
        reviewRequestNotifier,
        rematchNotifier,
        serverTimeProvider,
    )

    private fun sampleMessage(id: Long = 3L, imageUrl: String? = null) = ChatMessageResponse(
        id = id,
        roomId = 1L,
        senderId = 2L,
        messageType = if (imageUrl != null) ChatMessageType.IMAGE else ChatMessageType.TEXT,
        content = if (imageUrl != null) "chat/2/photo.png" else "안녕하세요",
        imageUrl = imageUrl,
        createdAt = LocalDateTime.of(2026, 7, 25, 12, 0),
        unreadCount = 1,
    )

    @Test
    @DisplayName("내 채팅방 목록을 조회한다")
    fun getMyRooms() {
        // 진행 중 방 + 종료된 방을 함께 준다 — nullable 필드(endedAt·endedReason·imageUrl)는
        // non-null 샘플이 하나는 있어야 openapi.yaml 스키마에 실린다(전부 null이면 필드가 통째로 빠진다).
        every { chatService.getMyRooms(any()) } returns listOf(
            ChatRoomResponse(
                roomId = 1L,
                sourceType = ChatRoomType.PERSONAL,
                counterpartMemberIds = listOf(2L),
                lastMessage = sampleMessage(),
                unreadCount = 2L,
                createdAt = LocalDateTime.of(2026, 7, 25, 11, 0),
                opensAt = LocalDateTime.of(2026, 7, 24, 0, 0),
                expiresAt = LocalDateTime.of(2026, 7, 27, 0, 0),
                isEnded = false,
                endedAt = null,
                endedReason = null,
                hasLeft = false,
                // 1:1 방은 이름이 없다.
                roomName = null,
                status = ChatRoomStatus.ACTIVE,
                reviewStatus = ChatRoomReviewStatus.NOT_OPENED,
                reviewId = null,
                isMuted = true,
            ),
            ChatRoomResponse(
                roomId = 2L,
                sourceType = ChatRoomType.REMATCH,
                counterpartMemberIds = listOf(3L),
                lastMessage = sampleMessage(id = 7L, imageUrl = "https://cdn.example.com/chat/3/photo.png"),
                unreadCount = 0L,
                createdAt = LocalDateTime.of(2026, 7, 18, 11, 0),
                opensAt = LocalDateTime.of(2026, 7, 17, 0, 0),
                expiresAt = LocalDateTime.of(2026, 7, 20, 0, 0),
                isEnded = true,
                endedAt = LocalDateTime.of(2026, 7, 19, 21, 30),
                endedReason = ChatEndReason.USER_ENDED,
                // 두 사람 방의 leave 는 종료로 위임돼 left_at 이 찍히지 않는다 — 이탈은 그룹에만 있다.
                hasLeft = false,
                roomName = null,
                status = ChatRoomStatus.ENDED,
                reviewStatus = ChatRoomReviewStatus.IN_PROGRESS,
                reviewId = 31L,
                isMuted = false,
            ),
        )

        mockMvc.perform(get("/api/v1/chat/rooms"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data[0].roomId").value(1L))
            .andExpect(jsonPath("$.data[0].unreadCount").value(2L))
            .andDo(
                document(
                    "chat-rooms",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("내 채팅방 목록")
                            .description("내가 참여한 채팅방 목록을 최근 대화순으로 조회합니다.")
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data[].roomId").description("채팅방 ID"),
                                fieldWithPath("data[].sourceType").description("채팅방 유형 (PERSONAL, GROUP, REMATCH)"),
                                fieldWithPath("data[].counterpartMemberIds[]").description("나를 제외한 참여 회원 ID 목록 (1:1이면 1명)"),
                                fieldWithPath("data[].lastMessage").description("마지막 메시지 (없으면 null)").optional(),
                                fieldWithPath("data[].lastMessage.id").description("메시지 ID").optional(),
                                fieldWithPath("data[].lastMessage.roomId").description("채팅방 ID").optional(),
                                fieldWithPath("data[].lastMessage.senderId").description("보낸 회원 ID").optional(),
                                fieldWithPath("data[].lastMessage.messageType").description("메시지 유형").optional(),
                                fieldWithPath("data[].lastMessage.content").description("메시지 내용 (IMAGE 는 S3 key)").optional(),
                                fieldWithPath("data[].lastMessage.imageUrl").description("IMAGE 열람용 presigned URL (아니면 null)").optional(),
                                fieldWithPath("data[].lastMessage.createdAt").description("메시지 생성일시").optional(),
                                fieldWithPath("data[].lastMessage.unreadCount")
                                    .description("이 메시지를 아직 읽지 않은, 발신자를 뺀 현재 참여자 수 (SYSTEM 은 항상 0)").optional(),
                                fieldWithPath("data[].lastMessage.parentMessage").type(JsonFieldType.OBJECT)
                                    .description("방 목록에서는 원문을 싣지 않아 항상 null").optional(),
                                fieldWithPath("data[].lastMessage.mentions[]").type(JsonFieldType.ARRAY)
                                    .description("언급 목록. 모양은 메시지 조회와 같다 (없으면 빈 배열)").optional(),
                                fieldWithPath("data[].unreadCount")
                                    .description("내가 안 읽은 메시지 수 (내가 보낸 메시지와 첫 대화 힌트는 세지 않는다)"),
                                fieldWithPath("data[].createdAt").description("채팅방 생성일시"),
                                fieldWithPath("data[].opensAt").description("채팅 개방 시각 (금요일 00:00)"),
                                fieldWithPath("data[].expiresAt").description("자동 종료 예정 시각 (월요일 00:00). 남은 시간 카운트다운 기준"),
                                fieldWithPath("data[].isEnded").description("종료 여부. true 면 전송·구독이 막히고 조회만 가능"),
                                fieldWithPath("data[].endedAt").description("실제 종료 시각 (종료 전 null)").optional(),
                                fieldWithPath("data[].endedReason")
                                    .description(
                                        "종료 사유 EXPIRED(기한 만료) / USER_ENDED(참여자 종료) / " +
                                            "INSUFFICIENT_MEMBERS(그룹 인원 미달 해체). 종료 전 null. " +
                                            "누가 종료했는지는 대화의 SYSTEM 메시지 senderId 로 확인",
                                    )
                                    .optional(),
                                fieldWithPath("data[].hasLeft")
                                    .description("내가 이 방을 나갔는지. 나간 방은 목록에 남지만 읽기 전용"),
                                fieldWithPath("data[].roomName")
                                    .description("그룹 방의 기본 이름 = 그 그룹이 만들어진 그룹 퀴즈의 주제. 1:1·재매칭은 null")
                                    .optional(),
                                fieldWithPath("data[].status")
                                    .description("방 상태 (서버 시각 기준) SCHEDULED(개방 전) / ACTIVE(대화 중) / ENDED(종료)"),
                                fieldWithPath("data[].reviewStatus")
                                    .description(
                                        "이 방의 내 평가 상태. NOT_APPLICABLE(평가 없는 방 — 재매칭) / " +
                                            "NOT_OPENED(아직 안 열림 — 방이 안 끝났거나 곧 열림) / NOT_STARTED / IN_PROGRESS / COMPLETED(평가 완료)",
                                    ),
                                fieldWithPath("data[].reviewId")
                                    .description("열린 평가의 ID (제출 경로 /member-reviews/{reviewId}/... 에 쓴다). 안 열렸으면 null")
                                    .optional(),
                                fieldWithPath("data[].isMuted")
                                    .description("이 방 알림을 껐는지. 꺼도 알림 센터에는 쌓이고 푸시만 가지 않는다"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("채팅방의 과거 메시지를 커서로 조회한다")
    fun getMessages() {
        every { chatService.getMessages(any(), any(), any(), any()) } returns ChatMessagesResponse(
            // IMAGE 메시지와 그 사진에 답장한 메시지를 섞는다. 값이 전부 null 이면 스키마에서 그 필드가 빠진다.
            messages = listOf(
                sampleMessage(id = 4L).copy(
                    parentMessage = ChatParentMessageResponse(
                        id = 3L,
                        senderId = 2L,
                        messageType = ChatMessageType.IMAGE,
                        content = "chat/2/photo.png",
                        imageUrl = "https://cdn.example.com/chat/2/photo.png",
                    ),
                ),
                sampleMessage(id = 3L, imageUrl = "https://cdn.example.com/chat/2/photo.png"),
                sampleMessage(id = 2L).copy(content = "@수민 안녕", mentions = listOf(ChatMentionDto(7L, 0, 3))),
                // 서버가 만든 첫 대화 힌트 — 보낸 사람이 없다.
                ChatMessageResponse(
                    id = 1L,
                    roomId = 1L,
                    senderId = null,
                    messageType = ChatMessageType.QUIZ_HINT,
                    content = """{"quizId":301,"kind":"SAME","question":"시간이 멈춘다면?","answer":"새벽 2시","hintQuestion":null}""",
                    imageUrl = null,
                    createdAt = LocalDateTime.of(2026, 7, 24, 0, 0),
                    unreadCount = 0,
                ),
            ),
            nextCursor = 2L,
            myLastReadMessageId = 3L,
        )

        mockMvc.perform(
            get("/api/v1/chat/rooms/{roomId}/messages", 1L)
                .param("cursor", "5")
                .param("size", "2"),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.nextCursor").value(2L))
            .andExpect(jsonPath("$.data.myLastReadMessageId").value(3L))
            .andDo(
                document(
                    "chat-messages",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    pathParameters(
                        parameterWithName("roomId").description("채팅방 ID"),
                    ),
                    queryParameters(
                        parameterWithName("cursor").description("이 메시지 ID 미만(더 과거)을 조회. 최초 조회 시 생략").optional(),
                        parameterWithName("size").description("조회 개수 (기본 30, 최대 100)").optional(),
                        parameterWithName("fromMessageId")
                            .description("답장 원문 ID. 주면 size 대신 이 메시지부터 cursor 앞까지 한 번에 준다(최대 1000개)")
                            .optional(),
                    ),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("과거 메시지 조회")
                            .description(
                                "채팅방 메시지를 최신순으로 조회합니다. cursor 미만(더 과거)으로 size 개. 응답의 nextCursor 로 위로 스크롤 페이징합니다. " +
                                    "답장 인용을 눌러 원문으로 이동할 때는 fromMessageId 를 줍니다.",
                            )
                            .pathParameters(
                                parameterWithName("roomId").description("채팅방 ID"),
                            )
                            .queryParameters(
                                parameterWithName("cursor").description("이 메시지 ID 미만(더 과거)을 조회. 최초 조회 시 생략").optional(),
                                parameterWithName("size").description("조회 개수 (기본 30, 최대 100)").optional(),
                                parameterWithName("fromMessageId")
                                    .description("답장 원문 ID. 주면 size 대신 이 메시지부터 cursor 앞까지 한 번에 준다(최대 1000개)")
                                    .optional(),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.messages[].id").description("메시지 ID"),
                                fieldWithPath("data.messages[].roomId").description("채팅방 ID"),
                                fieldWithPath("data.messages[].senderId")
                                    .description("보낸 회원 ID. 서버가 만든 첫 대화 힌트(QUIZ_HINT)는 null").optional(),
                                fieldWithPath("data.messages[].messageType")
                                    .description("메시지 유형 (TEXT, IMAGE, SYSTEM, QUIZ_HINT 첫 대화 힌트, QUIZ_CARD 질문 카드)"),
                                fieldWithPath("data.messages[].content")
                                    .description("메시지 내용 (IMAGE 는 S3 key, SYSTEM 은 사건 코드, QUIZ_HINT·QUIZ_CARD 는 JSON — docs/domains/chat.md)"),
                                fieldWithPath("data.messages[].imageUrl").description("IMAGE 열람용 presigned URL (아니면 null)").optional(),
                                fieldWithPath("data.messages[].createdAt").description("메시지 생성일시"),
                                fieldWithPath("data.messages[].unreadCount")
                                    .description("이 메시지를 아직 읽지 않은, 발신자를 뺀 현재 참여자 수. 0 이면 모두 읽음 (SYSTEM·QUIZ_HINT 는 항상 0)"),
                                fieldWithPath("data.messages[].parentMessage").description("답장이면 인용한 원문 (아니면 null)").optional(),
                                fieldWithPath("data.messages[].parentMessage.id").description("원문 메시지 ID").optional(),
                                fieldWithPath("data.messages[].parentMessage.senderId").description("원문을 보낸 회원 ID").optional(),
                                fieldWithPath("data.messages[].parentMessage.messageType")
                                    .description("원문 유형 (TEXT, IMAGE, QUIZ_CARD)").optional(),
                                fieldWithPath("data.messages[].parentMessage.content")
                                    .description("원문 내용 (IMAGE 는 S3 key, QUIZ_CARD 는 JSON)").optional(),
                                fieldWithPath("data.messages[].parentMessage.imageUrl")
                                    .description("IMAGE 원문 열람용 presigned URL (아니면 null)").optional(),
                                fieldWithPath("data.messages[].mentions[]")
                                    .description("그룹 방에서 언급한 회원과 본문 위치 (없으면 빈 배열). 전송 프레임의 mentions 와 같은 모양"),
                                fieldWithPath("data.messages[].mentions[].memberId").description("언급된 회원 ID").optional(),
                                fieldWithPath("data.messages[].mentions[].start")
                                    .description("content 에서 @ 의 위치 (UTF-16 단위, 0부터)").optional(),
                                fieldWithPath("data.messages[].mentions[].end")
                                    .description("닉네임 바로 다음 위치 (UTF-16 단위, 포함하지 않음)").optional(),
                                fieldWithPath("data.nextCursor").description("다음 페이지 커서 (더 없으면 null)").optional(),
                                fieldWithPath("data.myLastReadMessageId")
                                    .description("조회한 시점의 내 읽음 위치 (읽은 적이 없으면 null). 재입장 구분선에는 첫 조회의 값을 쓴다")
                                    .optional(),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("채팅방을 읽음 처리하고 커서가 전진했으면 READ 이벤트를 발행한다")
    fun read() {
        val event = ChatReadEvent(roomId = 1L, memberId = 1L, previousLastReadMessageId = 7L, lastReadMessageId = 10L)
        every { chatService.markAsRead(any(), 1L, 10L) } returns event

        mockMvc.perform(
            post("/api/v1/chat/rooms/{roomId}/read", 1L)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(ChatReadRequest(lastReadMessageId = 10L))),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andDo(
                document(
                    "chat-read",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    pathParameters(
                        parameterWithName("roomId").description("채팅방 ID"),
                    ),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("읽음 처리")
                            .description(
                                "채팅방의 읽음 위치를 lastReadMessageId 까지 전진시킵니다. " +
                                    "커서가 실제로 전진하면 방 토픽(/sub/chat/rooms/{roomId})에 " +
                                    "{type: \"READ\", roomId, memberId, previousLastReadMessageId, lastReadMessageId} 프레임을 발행합니다.",
                            )
                            .pathParameters(
                                parameterWithName("roomId").description("채팅방 ID"),
                            )
                            .requestFields(
                                fieldWithPath("lastReadMessageId").description("마지막으로 읽은 메시지 ID"),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data").description("응답 데이터 (없음)").optional(),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )

        verify { messagingTemplate.convertAndSend("/sub/chat/rooms/1", event) }
    }

    @Test
    @DisplayName("커서가 전진하지 않은 읽음 처리는 READ 이벤트를 발행하지 않는다")
    fun readWithoutAdvance() {
        every { chatService.markAsRead(any(), 1L, 10L) } returns null

        mockMvc.perform(
            post("/api/v1/chat/rooms/{roomId}/read", 1L)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(ChatReadRequest(lastReadMessageId = 10L))),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))

        verify(exactly = 0) { messagingTemplate.convertAndSend(any<String>(), any<Any>()) }
    }

    @Test
    @DisplayName("1:1 채팅을 종료한다")
    fun end() {
        every { chatRoomEndService.endByUser(any(), any(), any()) } returns sampleMessage()

        mockMvc.perform(post("/api/v1/chat/rooms/{roomId}/end", 1L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andDo { verify { chatRoomEndService.endByUser(1L, any(), serverNow) } }
            .andDo(
                document(
                    "chat-end",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    pathParameters(
                        parameterWithName("roomId").description("채팅방 ID"),
                    ),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("채팅 종료")
                            .description(
                                "1:1 채팅을 종료합니다. 종료되면 전송·구독이 막히고 평가가 열립니다. " +
                                    "이미 종료된 방에 다시 요청해도 성공으로 답합니다(재시도 대비). " +
                                    "누가 종료했는지는 대화에 남는 SYSTEM 메시지(content=USER_LEFT)의 senderId 로 확인합니다.",
                            )
                            .pathParameters(
                                parameterWithName("roomId").description("채팅방 ID"),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data").description("응답 데이터 (없음)").optional(),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("채팅방에서 나간다")
    fun leave() {
        every { chatRoomEndService.leave(any(), any(), any()) } returns ChatLeaveResult(
            systemMessages = listOf(sampleMessage()),
            isRoomEnded = false,
        )

        mockMvc.perform(post("/api/v1/chat/rooms/{roomId}/leave", 1L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andDo { verify { chatRoomEndService.leave(1L, any(), serverNow) } }
            .andDo(
                document(
                    "chat-leave",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    pathParameters(
                        parameterWithName("roomId").description("채팅방 ID"),
                    ),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("채팅방 나가기")
                            .description(
                                "그룹 방에서 나만 빠지고 방은 남은 인원으로 유지됩니다. " +
                                    "나간 사실은 SYSTEM 메시지(content=MEMBER_LEFT, senderId=나간 회원)로 브로드캐스트됩니다. " +
                                    "이탈로 잔여 인원이 1명이 되면 방이 해체되고(endedReason=INSUFFICIENT_MEMBERS) " +
                                    "SYSTEM 메시지(content=INSUFFICIENT_MEMBERS)가 한 건 더 발행됩니다. " +
                                    "두 사람 방(1:1·재매칭)은 종료(end)와 동일하게 처리됩니다(USER_LEFT). " +
                                    "이미 나갔거나 끝난 방에 다시 요청해도 성공으로 답합니다(멱등). " +
                                    "방이 끝나면(해체·두 사람 방) 나간 사람을 포함한 참여자 전원에게 평가가 열립니다. " +
                                    "열려 있는 그룹 방에서 나가면 나간 사람의 평가가 바로 열리고 평가 요청 알림이 갑니다.",
                            )
                            .pathParameters(
                                parameterWithName("roomId").description("채팅방 ID"),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data").description("응답 데이터 (없음)").optional(),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )

        verify(exactly = 0) { endedChatReviewOpener.openFor(any()) }
        verify(exactly = 0) { reviewRequestNotifier.notifyFor(any()) }
        verify(exactly = 0) { endedChatReviewOpener.openForLeaver(any(), any(), any()) }
    }

    @Test
    @DisplayName("열린 그룹 방에서 나가면 나간 사람의 평가를 열고 평가 요청을 남긴다")
    fun leaveOpenGroupRoom() {
        every { chatRoomEndService.leave(any(), any(), any()) } returns ChatLeaveResult(
            systemMessages = listOf(sampleMessage()),
            isRoomEnded = false,
            hasLeftOpenRoom = true,
        )
        every { endedChatReviewOpener.openForLeaver(any(), any(), any()) } returns true

        mockMvc.perform(post("/api/v1/chat/rooms/{roomId}/leave", 1L))
            .andExpect(status().isOk)

        verify(exactly = 1) { endedChatReviewOpener.openForLeaver(1L, any(), any()) }
        verify(exactly = 1) { reviewRequestNotifier.notifyLeaver(1L, any()) }
        verify(exactly = 0) { endedChatReviewOpener.openFor(any()) }
    }

    @Test
    @DisplayName("나간 사람 평가를 못 열었으면 평가 요청을 보내지 않는다")
    fun leaveOpenGroupRoomWithoutReview() {
        every { chatRoomEndService.leave(any(), any(), any()) } returns ChatLeaveResult(
            systemMessages = listOf(sampleMessage()),
            isRoomEnded = false,
            hasLeftOpenRoom = true,
        )
        every { endedChatReviewOpener.openForLeaver(any(), any(), any()) } returns false

        mockMvc.perform(post("/api/v1/chat/rooms/{roomId}/leave", 1L))
            .andExpect(status().isOk)

        verify(exactly = 0) { reviewRequestNotifier.notifyLeaver(any(), any()) }
    }

    @Test
    @DisplayName("나가서 방이 끝나면 평가를 열고 평가 요청 알림을 남긴다")
    fun leaveEndingRoom() {
        every { chatRoomEndService.leave(any(), any(), any()) } returns ChatLeaveResult(
            systemMessages = listOf(sampleMessage()),
            isRoomEnded = true,
        )

        mockMvc.perform(post("/api/v1/chat/rooms/{roomId}/leave", 1L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))

        verify(exactly = 1) { endedChatReviewOpener.openFor(listOf(1L)) }
        verify(exactly = 1) { reviewRequestNotifier.notifyFor(listOf(1L)) }
        verify(exactly = 1) { rematchNotifier.notifyWaitingRequestsFor(listOf(1L)) }
    }

    @Test
    @DisplayName("채팅방 알림을 끈다")
    fun mute() {
        every { chatService.setMuted(any(), any(), any()) } returns Unit

        mockMvc.perform(put("/api/v1/chat/rooms/{roomId}/mute", 1L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andDo(
                document(
                    "chat-mute",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    pathParameters(
                        parameterWithName("roomId").description("채팅방 ID"),
                    ),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("채팅방 알림 끄기")
                            .description(
                                "이 방의 채팅 알림(새 메시지·방 오픈·첫 메시지 리마인드·종료 임박·투표 생성/마감) 푸시를 끕니다. " +
                                    "알림 센터에는 그대로 쌓이고, 평가 요청 같은 매칭 알림은 계속 옵니다. 다시 요청해도 성공(멱등).",
                            )
                            .pathParameters(
                                parameterWithName("roomId").description("채팅방 ID"),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data").description("응답 데이터 (없음)").optional(),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )

        verify { chatService.setMuted(any(), 1L, true) }
    }

    @Test
    @DisplayName("채팅방 알림을 다시 켠다")
    fun unmute() {
        every { chatService.setMuted(any(), any(), any()) } returns Unit

        mockMvc.perform(delete("/api/v1/chat/rooms/{roomId}/mute", 1L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andDo(
                document(
                    "chat-unmute",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    pathParameters(
                        parameterWithName("roomId").description("채팅방 ID"),
                    ),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("채팅방 알림 켜기")
                            .description("끈 방 알림을 다시 켭니다. 켜진 방에 요청해도 성공(멱등).")
                            .pathParameters(
                                parameterWithName("roomId").description("채팅방 ID"),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data").description("응답 데이터 (없음)").optional(),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )

        verify { chatService.setMuted(any(), 1L, false) }
    }

    @Test
    @DisplayName("종료된 채팅방을 내 목록에서 숨긴다")
    fun hide() {
        every { chatService.hideRoom(any(), any()) } returns Unit

        mockMvc.perform(delete("/api/v1/chat/rooms/{roomId}", 1L))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andDo(
                document(
                    "chat-hide",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    pathParameters(
                        parameterWithName("roomId").description("채팅방 ID"),
                    ),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("채팅방 숨기기")
                            .description(
                                "종료된 방을 내 채팅방 목록에서만 제거합니다. " +
                                    "상대 목록과 대화 내용은 그대로 남고, 방을 나가는 것도 아니라 상대에게는 아무 알림도 가지 않습니다. " +
                                    "roomId 로 메시지를 조회하는 것은 계속 됩니다. " +
                                    "이미 숨긴 방에 다시 요청해도 성공으로 답합니다(멱등). " +
                                    "아직 진행 중인 방은 7006(아직 종료되지 않은 채팅방입니다)으로 거절합니다.",
                            )
                            .pathParameters(
                                parameterWithName("roomId").description("채팅방 ID"),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data").description("응답 데이터 (없음)").optional(),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )

        verify { chatService.hideRoom(any(), 1L) }
    }

    @Test
    @DisplayName("이미지 전송용 업로드 URL을 발급한다")
    fun issueImageUploadUrls() {
        every { chatService.issueImageUploadUrls(any(), any(), any()) } returns ChatImageUploadUrlsResponse(
            uploads = listOf(
                ChatImageUploadUrlResponse(
                    objectKey = "chat/2/abc-uuid",
                    uploadUrl = "https://bucket.s3.ap-northeast-2.amazonaws.com/chat/2/abc-uuid?sig=...",
                ),
            ),
        )

        mockMvc.perform(
            post("/api/v1/chat/rooms/{roomId}/image-upload-urls", 1L)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        ChatImageUploadUrlsRequest(
                            files = listOf(ChatImageUploadFileRequest(contentType = "image/jpeg", contentLength = 20480)),
                        ),
                    ),
                ),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.uploads[0].objectKey").value("chat/2/abc-uuid"))
            .andDo(
                document(
                    "chat-image-upload-urls",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    pathParameters(
                        parameterWithName("roomId").description("채팅방 ID"),
                    ),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("Chat")
                            .summary("이미지 업로드 URL 발급")
                            .description("이미지 전송용 presigned PUT URL을 발급합니다. 업로드 후 messageType=IMAGE, content=objectKey 로 전송합니다. 방 멤버만 호출 가능합니다.")
                            .pathParameters(
                                parameterWithName("roomId").description("채팅방 ID"),
                            )
                            .requestFields(
                                fieldWithPath("files[].contentType").description("이미지 MIME 타입 (image/* 만 허용)"),
                                fieldWithPath("files[].contentLength").description("이미지 바이트 크기 (최대 10MB)"),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.uploads[].objectKey").description("업로드 후 메시지 content 로 전송할 S3 key"),
                                fieldWithPath("data.uploads[].uploadUrl").description("presigned PUT 업로드 URL"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)"),
                            )
                            .build(),
                    ),
                ),
            )
    }
}
