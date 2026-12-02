package com.ditto.api.chat.controller

import com.ditto.api.chat.dto.ChatImageUploadUrlsRequest
import com.ditto.api.chat.dto.ChatImageUploadUrlsResponse
import com.ditto.api.chat.dto.ChatMessagesResponse
import com.ditto.api.chat.dto.ChatReadRequest
import com.ditto.api.chat.dto.ChatRoomResponse
import com.ditto.api.chat.service.ChatRoomEndService
import com.ditto.api.chat.service.ChatService
import com.ditto.api.chat.websocket.ChatStompDestinations
import com.ditto.api.config.auth.MemberPrincipal
import com.ditto.api.notification.notifier.RematchNotifier
import com.ditto.api.notification.notifier.ReviewRequestNotifier
import com.ditto.api.review.service.EndedChatReviewOpener
import com.ditto.api.system.ServerTimeProvider
import com.ditto.common.logging.Loggable
import com.ditto.common.response.ApiResponse
import jakarta.validation.Valid
import java.time.LocalDateTime
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
class ChatController(
    private val chatService: ChatService,
    private val chatRoomEndService: ChatRoomEndService,
    private val messagingTemplate: SimpMessagingTemplate,
    private val endedChatReviewOpener: EndedChatReviewOpener,
    private val reviewRequestNotifier: ReviewRequestNotifier,
    private val rematchNotifier: RematchNotifier,
    private val serverTimeProvider: ServerTimeProvider,
) {

    @GetMapping("/api/v1/chat/rooms")
    fun getMyRooms(
        @AuthenticationPrincipal principal: MemberPrincipal,
    ): ApiResponse<List<ChatRoomResponse>> =
        ApiResponse.ok(chatService.getMyRooms(principal.memberId))

    @GetMapping("/api/v1/chat/rooms/{roomId}/messages")
    fun getMessages(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable roomId: Long,
        @RequestParam(required = false) cursor: Long?,
        @RequestParam(required = false, defaultValue = "30") size: Int,
        @RequestParam(required = false) fromMessageId: Long?,
    ): ApiResponse<ChatMessagesResponse> =
        ApiResponse.ok(chatService.getMessages(principal.memberId, roomId, cursor, size, fromMessageId))

    /** 읽음 처리. 커서가 전진했을 때만 READ 이벤트를 발행한다(트랜잭션 커밋 뒤). */
    @PostMapping("/api/v1/chat/rooms/{roomId}/read")
    fun read(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable roomId: Long,
        @RequestBody request: ChatReadRequest,
    ): ApiResponse<Unit> {
        chatService.markAsRead(principal.memberId, roomId, request.lastReadMessageId)
            ?.let { messagingTemplate.convertAndSend(ChatStompDestinations.roomTopic(roomId), it) }
        return ApiResponse.ok(Unit)
    }

    /**
     * 1:1 채팅 종료 — 일반 매칭과 재매칭 방 모두 해당한다(그룹은 이 경로로 끝낼 수 없다).
     * 이미 끝난 방에 다시 요청해도 성공으로 답한다(더블 탭·재시도 대비).
     *
     * 이번 요청이 실제로 끝냈을 때만 종료 SYSTEM 메시지를 발행하고 평가를 연다 — 상대 화면이
     * 그때 바로 "상대방이 채팅을 종료했습니다"로 바뀌어야 하는데, 종료된 방은 재구독이 막혀
     * 나중에 따라잡을 수 없기 때문이다. 둘 다 서비스 트랜잭션이 커밋된 뒤에 일어난다.
     *
     * 평가 열기가 실패해도 이 요청은 성공으로 답한다 — 종료는 이미 확정됐고, 놓친 평가는
     * 스케줄러의 누락 복구가 줍는다(계획서 ⑤-1의 at-least-once 계약).
     * 재매칭 방은 평가를 열지 않으므로 이 호출이 곧바로 아무 일도 하지 않는다.
     *
     * 종료 시각은 서버 시각이다. 시크릿 매칭이 이 시각을 라운드 시각과 비교해서다.
     */
    @Loggable
    @PostMapping("/api/v1/chat/rooms/{roomId}/end")
    fun end(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable roomId: Long,
    ): ApiResponse<Unit> {
        chatRoomEndService.endByUser(roomId, principal.memberId, serverTimeProvider.now())
            ?.let {
                messagingTemplate.convertAndSend(ChatStompDestinations.roomTopic(roomId), it)
                endedChatReviewOpener.openFor(listOf(roomId))
                reviewRequestNotifier.notifyFor(listOf(roomId))
            }
        return ApiResponse.ok(Unit)
    }

    /**
     * 방 나가기. 처리 규칙(두 사람 방 위임·인원 미달 해체·멱등)은 [ChatRoomEndService.leave] 참고.
     * 나가기 시각도 [end]와 같은 이유로 서버 시각이다.
     *
     * 해체로 끝난 방도 [end]와 같은 후처리를 탄다. 나간 사람도 평가 명단에 있어서 해체 방도 평가가 열린다.
     */
    @Loggable
    @PostMapping("/api/v1/chat/rooms/{roomId}/leave")
    fun leave(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable roomId: Long,
    ): ApiResponse<Unit> {
        val now = serverTimeProvider.now()
        val result = chatRoomEndService.leave(roomId, principal.memberId, now)
        result.systemMessages.forEach {
            messagingTemplate.convertAndSend(ChatStompDestinations.roomTopic(roomId), it)
        }
        if (result.isRoomEnded) {
            endedChatReviewOpener.openFor(listOf(roomId))
            reviewRequestNotifier.notifyFor(listOf(roomId))
            rematchNotifier.notifyWaitingRequestsFor(listOf(roomId))
        }
        if (result.hasLeftOpenRoom) {
            openReviewForLeaver(roomId, principal.memberId, now)
        }
        return ApiResponse.ok(Unit)
    }

    /**
     * 종료된 방을 내 목록에서만 감춘다. 처리 규칙은 [ChatService.hideRoom] 참고.
     *
     * DELETE 가 지우는 대상은 방이 아니라 내 목록의 항목이다. 메시지도 상대 목록도 그대로 남는다.
     */
    @Loggable
    @DeleteMapping("/api/v1/chat/rooms/{roomId}")
    fun hide(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable roomId: Long,
    ): ApiResponse<Unit> {
        chatService.hideRoom(principal.memberId, roomId)
        return ApiResponse.ok(Unit)
    }

    /** 이 방 알림을 끈다. 푸시만 막고 알림 센터에는 쌓인다. 규칙은 [ChatService.setMuted] 참고. */
    @Loggable
    @PutMapping("/api/v1/chat/rooms/{roomId}/mute")
    fun mute(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable roomId: Long,
    ): ApiResponse<Unit> {
        chatService.setMuted(principal.memberId, roomId, muted = true)
        return ApiResponse.ok(Unit)
    }

    /** 이 방 알림을 다시 켠다. */
    @Loggable
    @DeleteMapping("/api/v1/chat/rooms/{roomId}/mute")
    fun unmute(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable roomId: Long,
    ): ApiResponse<Unit> {
        chatService.setMuted(principal.memberId, roomId, muted = false)
        return ApiResponse.ok(Unit)
    }

    /** 이미지 전송용 presigned PUT URL 발급 (방 멤버만). 업로드 후 messageType=IMAGE, content=objectKey 로 전송. */
    @PostMapping("/api/v1/chat/rooms/{roomId}/image-upload-urls")
    fun issueImageUploadUrls(
        @AuthenticationPrincipal principal: MemberPrincipal,
        @PathVariable roomId: Long,
        @Valid @RequestBody request: ChatImageUploadUrlsRequest,
    ): ApiResponse<ChatImageUploadUrlsResponse> =
        ApiResponse.ok(chatService.issueImageUploadUrls(principal.memberId, roomId, request))

    private fun openReviewForLeaver(roomId: Long, memberId: Long, leftAt: LocalDateTime) {
        if (!endedChatReviewOpener.openForLeaver(roomId, memberId, leftAt)) {
            return
        }
        reviewRequestNotifier.notifyLeaver(roomId, memberId)
    }
}
