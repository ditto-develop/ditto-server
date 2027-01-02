package com.ditto.api.admin.qa

import com.ditto.api.chat.controller.ChatController
import com.ditto.api.chat.dto.ChatReadRequest
import com.ditto.api.chat.dto.ChatSendRequest
import com.ditto.api.chat.quiz.QuizHintService
import com.ditto.api.chat.websocket.ChatStompController
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.review.entity.ExitReason
import com.ditto.domain.review.entity.MeetingStatus
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/** QA 콘솔의 채팅방 화면과 더미의 전송(STOMP 핸들러)·읽음·나가기·종료. */
@Controller
class AdminQaRoomController(
    private val adminQaRoomService: AdminQaRoomService,
    private val qaDummies: QaDummies,
    private val qaMemberLabels: QaMemberLabels,
    private val qaRoomReviews: QaRoomReviews,
    private val chatController: ChatController,
    private val chatStompController: ChatStompController,
    private val quizHintService: QuizHintService,
) {
    @GetMapping("/admin/qa/rooms/{roomId}")
    fun page(@PathVariable roomId: Long, model: Model, redirectAttributes: RedirectAttributes): String {
        val room = when (val lookup = adminQaRoomService.findRoom(roomId)) {
            is QaRoomLookup.Found -> lookup.view
            QaRoomLookup.NotFound -> {
                redirectAttributes.addFlashAttribute("error", "없는 채팅방입니다: #$roomId")
                return QaRoutes.ROOMS_SECTION
            }
            QaRoomLookup.WithoutDummy -> {
                redirectAttributes.addFlashAttribute("error", "실회원끼리의 채팅방은 콘솔에서 열지 않습니다: #$roomId")
                return QaRoutes.ROOMS_SECTION
            }
        }
        model.addAttribute("room", room)
        model.addAttribute("reviews", qaRoomReviews.findDummyReviews(roomId))
        model.addAttribute("meetingStatuses", MeetingStatus.entries)
        model.addAttribute("exitReasons", ExitReason.entries)
        model.addAttribute("bulkReviewDescription", QaBulkReviewAnswer.description)
        model.addAttribute("bulkRematchChoices", QaBulkRematchChoice.entries)
        model.addAttribute("timelineSize", AdminQaRoomService.TIMELINE_SIZE)
        model.addAttribute("messagePresets", QaMessagePreset.entries)
        model.addAttribute("sampleVoteDescription", QaSampleVote.description)
        model.addAttribute("active", "qa")
        return "qa/room"
    }

    /**
     * 빠른 입력([preset])이 있으면 [content] 대신 그 메시지들을 보낸다. 중간에 거부되면 거기서 멈춘다.
     * [parentMessageId]는 직접 입력한 메시지에만 붙인다.
     */
    @PostMapping("/admin/qa/rooms/{roomId}/messages")
    fun sendMessages(
        @PathVariable roomId: Long,
        @RequestParam dummyId: Long,
        @RequestParam(required = false) content: String?,
        @RequestParam(required = false) preset: QaMessagePreset?,
        @RequestParam(required = false) parentMessageId: Long?,
        redirectAttributes: RedirectAttributes,
    ): String {
        val requests = preset?.contents()?.map { ChatSendRequest(content = it) }
            ?: listOf(ChatSendRequest(content = content.orEmpty(), parentMessageId = parentMessageId))
        redirectAttributes.flashDummyAction(qaMemberLabels.one(dummyId), "메시지 ${requests.size}개 전송") {
            val sender = authenticationOf(dummyId)
            requests.forEach { chatStompController.sendMessage(roomId, it, sender) }
        }
        return QaRoutes.room(roomId)
    }

    @PostMapping("/admin/qa/dummies/{dummyId}/rooms/{roomId}/read")
    fun readAsDummy(
        @PathVariable dummyId: Long,
        @PathVariable roomId: Long,
        redirectAttributes: RedirectAttributes,
    ): String {
        redirectAttributes.flashDummyAction(qaMemberLabels.one(dummyId), "끝까지 읽기") {
            readLatest(dummyId, roomId)
        }
        return QaRoutes.room(roomId)
    }

    @PostMapping("/admin/qa/rooms/{roomId}/read-all-dummies")
    fun readAsAllDummies(@PathVariable roomId: Long, redirectAttributes: RedirectAttributes): String {
        redirectAttributes.flashEachDummyAction(
            "방 #$roomId 더미 모두 끝까지 읽기",
            adminQaRoomService.findActiveDummiesIn(roomId),
        ) { dummy -> readLatest(dummy.id, roomId) }
        return QaRoutes.room(roomId)
    }

    @PostMapping("/admin/qa/dummies/{dummyId}/rooms/{roomId}/leave")
    fun leaveAsDummy(
        @PathVariable dummyId: Long,
        @PathVariable roomId: Long,
        redirectAttributes: RedirectAttributes,
    ): String {
        redirectAttributes.flashDummyAction(qaMemberLabels.one(dummyId), "방 #$roomId 나가기") {
            chatController.leave(qaDummies.requireActiveDummyPrincipal(dummyId), roomId)
        }
        return QaRoutes.room(roomId)
    }

    @PostMapping("/admin/qa/dummies/{dummyId}/rooms/{roomId}/end")
    fun endAsDummy(
        @PathVariable dummyId: Long,
        @PathVariable roomId: Long,
        redirectAttributes: RedirectAttributes,
    ): String {
        redirectAttributes.flashDummyAction(qaMemberLabels.one(dummyId), "방 #$roomId 채팅 종료") {
            chatController.end(qaDummies.requireActiveDummyPrincipal(dummyId), roomId)
        }
        return QaRoutes.room(roomId)
    }

    /** 힌트 표시와 메시지를 지운다. 방이 열려 있으면 다음 주기(1분 안)에 다시 만들어진다. */
    @PostMapping("/admin/qa/rooms/{roomId}/hint/reset")
    fun resetHint(@PathVariable roomId: Long, redirectAttributes: RedirectAttributes): String {
        val removed = quizHintService.resetHint(roomId)
        log.info { "QA 콘솔: 방 #$roomId 첫 대화 힌트 다시 만들기 — 지운 표시 ${if (removed) "있음" else "없음"}" }
        redirectAttributes.addFlashAttribute(
            "message",
            if (removed) "방 #$roomId 의 첫 대화 힌트를 지웠습니다. 방이 열려 있으면 1분 안에 다시 만들어집니다."
            else "방 #$roomId 에는 지울 힌트가 없습니다.",
        )
        return QaRoutes.room(roomId)
    }

    private fun readLatest(dummyId: Long, roomId: Long) {
        val latestMessageId = adminQaRoomService.findLatestMessageId(roomId)
            ?: throw WarnException(ErrorCode.BAD_REQUEST, "읽을 메시지가 없습니다.")
        chatController.read(qaDummies.requireActiveDummyPrincipal(dummyId), roomId, ChatReadRequest(latestMessageId))
    }

    /** STOMP 핸들러는 세션 principal 을 받으므로 앱 연결과 같은 모양으로 만든다. */
    private fun authenticationOf(dummyId: Long): Authentication =
        UsernamePasswordAuthenticationToken(qaDummies.requireActiveDummyPrincipal(dummyId), null, emptyList())

    companion object {
        private val log = KotlinLogging.logger {}
    }
}
