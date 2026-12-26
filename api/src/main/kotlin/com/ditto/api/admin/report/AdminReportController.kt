package com.ditto.api.admin.report

import com.ditto.api.admin.auth.AdminPrincipal
import com.ditto.api.admin.report.dto.ReviewDecision
import com.ditto.api.notification.notifier.ReportSanctionNotifier
import com.ditto.api.system.ServerTimeProvider
import com.ditto.common.exception.WarnException
import com.ditto.domain.memberreport.entity.MemberReportStatus
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * 신고 검토 화면. 접수 대기열(24시간 안에 검토)과 검토에 필요한 이력·차수·가이드라인을 보여 준다.
 */
@Controller
class AdminReportController(
    private val adminReportService: AdminReportService,
    private val adminReportReviewService: AdminReportReviewService,
    private val reportSanctionNotifier: ReportSanctionNotifier,
    private val serverTimeProvider: ServerTimeProvider,
) {

    @GetMapping("/admin/reports")
    fun list(
        @RequestParam(required = false) status: MemberReportStatus?,
        model: Model,
    ): String {
        val selected = status ?: MemberReportStatus.RECEIVED
        model.addAttribute("reports", adminReportService.listReports(selected, serverTimeProvider.now()))
        model.addAttribute("statuses", MemberReportStatus.entries)
        model.addAttribute("statusCounts", adminReportService.countReportsByStatus())
        model.addAttribute("selected", selected)
        model.addAttribute("active", "report")
        return "report/list"
    }

    @GetMapping("/admin/reports/{id}")
    fun detail(@PathVariable id: Long, model: Model): String {
        model.addAttribute("report", adminReportService.getReportDetail(id, serverTimeProvider.now()))
        model.addAttribute("decisions", ReviewDecision.entries)
        model.addAttribute("active", "report")
        return "report/detail"
    }

    @PostMapping("/admin/reports/{id}/action")
    fun review(
        @PathVariable id: Long,
        @RequestParam decision: ReviewDecision,
        @RequestParam(required = false) reviewNote: String?,
        @AuthenticationPrincipal admin: AdminPrincipal,
        redirectAttributes: RedirectAttributes,
    ): String {
        runCatching {
            adminReportReviewService.review(
                reportId = id,
                decision = decision,
                note = reviewNote?.takeIf { it.isNotBlank() },
                admin = admin,
                now = serverTimeProvider.now(),
            )
        }
            .onSuccess { sanction ->
                log.info { "어드민[${admin.displayName}] 이 신고 #$id 를 ${decision.name} 로 처리" }
                // 검토 트랜잭션이 커밋된 뒤라 알림 실패가 검토를 되돌리지 않는다(notifier 가 실패를 삼킨다).
                sanction?.let(reportSanctionNotifier::notifyImposed)
                redirectAttributes.addFlashAttribute("message", reviewedMessage(id, decision))
            }
            .onFailure { e ->
                // 입력값·상태 오류(WarnException)는 화면에 안내하고, 예기치 못한 예외는 전역 핸들러로 전파한다.
                if (e !is WarnException) throw e
                redirectAttributes.addFlashAttribute("error", e.message)
            }
        return "redirect:/admin/reports/$id"
    }

    @PostMapping("/admin/reports/{id}/comment-visibility")
    fun changeCommentVisibility(
        @PathVariable id: Long,
        @RequestParam hidden: Boolean,
        @AuthenticationPrincipal admin: AdminPrincipal,
        redirectAttributes: RedirectAttributes,
    ): String {
        runCatching { adminReportService.changeCommentVisibility(id, hidden) }
            .onSuccess {
                log.info { "어드민[${admin.displayName}] 이 신고 #$id 의 댓글을 ${if (hidden) "가림" else "다시 보이게 함"}" }
                redirectAttributes.addFlashAttribute("message", if (hidden) "댓글을 가렸습니다." else "댓글을 다시 보이게 했습니다.")
            }
            .onFailure { e ->
                if (e !is WarnException) throw e
                redirectAttributes.addFlashAttribute("error", e.message)
            }
        return "redirect:/admin/reports/$id"
    }

    @PostMapping("/admin/reports/{id}/comment-deletion")
    fun deleteComment(
        @PathVariable id: Long,
        @AuthenticationPrincipal admin: AdminPrincipal,
        redirectAttributes: RedirectAttributes,
    ): String {
        runCatching { adminReportService.deleteComment(id) }
            .onSuccess {
                log.info { "어드민[${admin.displayName}] 이 신고 #$id 의 댓글을 지움" }
                redirectAttributes.addFlashAttribute("message", "신고 #$id 의 댓글을 지웠습니다.")
            }
            .onFailure { e ->
                if (e !is WarnException) throw e
                redirectAttributes.addFlashAttribute("error", e.message)
            }
        return "redirect:/admin/reports/$id"
    }

    private fun reviewedMessage(reportId: Long, decision: ReviewDecision): String {
        val reviewed = "신고 #$reportId 처리를 마쳤습니다: ${decision.description}"
        if (decision != ReviewDecision.REJECT_ABUSIVE) return reviewed
        return "$reviewed. 신고자는 '제재 관리'에서 따로 제재하세요."
    }

    companion object {
        private val log = KotlinLogging.logger {}
    }
}
