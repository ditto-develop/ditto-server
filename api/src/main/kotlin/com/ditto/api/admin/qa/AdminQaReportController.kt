package com.ditto.api.admin.qa

import com.ditto.api.admin.qa.dto.QaReportForm
import com.ditto.api.userreport.controller.UserReportController
import com.ditto.api.userreport.dto.CreateUserReportRequest
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import jakarta.validation.Validator
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/** 더미의 신고. 앱 신고 API 를 더미 principal 로 불러 중복 신고 거부·차단 생성까지 앱과 같게 한다. */
@Controller
class AdminQaReportController(
    private val qaDummies: QaDummies,
    private val qaMemberLabels: QaMemberLabels,
    private val userReportController: UserReportController,
    private val validator: Validator,
) {
    @PostMapping("/admin/qa/reports")
    fun reportAsDummy(@ModelAttribute form: QaReportForm, redirectAttributes: RedirectAttributes): String {
        val dummyId = form.dummyId
            ?: return redirectAttributes.rejectMissingSelection("신고하는 더미를 골라야 신고할 수 있습니다.")
        val request = form.toRequestOrNull()
            ?: return redirectAttributes.rejectMissingSelection("신고할 회원을 고르거나 회원 ID를 넣어야 신고할 수 있습니다.")

        val members = qaMemberLabels.load(listOf(dummyId, request.reportedMemberId))
        redirectAttributes.flashDummyActionWithResult(
            members.of(dummyId),
            "${members.of(request.reportedMemberId).label} 신고",
        ) {
            validateLikeApp(request)
            createUserReportAsDummy(request, dummyId).data?.let { "신고 #${it.id}" }
        }
        return QaRoutes.REPORT_SECTION
    }

    private fun RedirectAttributes.rejectMissingSelection(text: String): String {
        flashRejection(text)
        return QaRoutes.REPORT_SECTION
    }

    /** 컨트롤러를 직접 부르면 @Valid 가 돌지 않아 앱과 같은 요청 검증을 여기서 한다. 문구 순서는 매번 같게 정렬한다. */
    private fun validateLikeApp(request: CreateUserReportRequest) {
        val messages = validator.validate(request).map { it.message }.sorted()
        if (messages.isEmpty()) return
        throw WarnException(ErrorCode.BAD_REQUEST, messages.joinToString(" "))
    }

    private fun createUserReportAsDummy(request: CreateUserReportRequest, dummyId: Long) =
        runCatching { userReportController.createUserReport(request, qaDummies.requireActiveDummyPrincipal(dummyId)) }
            .getOrElse { failure ->
                if (failure !is WarnException) throw failure
                throw failure.withQaHint()
            }

    private fun WarnException.withQaHint(): WarnException {
        val hint = when (errorCode) {
            ErrorCode.DUPLICATE_REPORT -> "검토를 끝내거나 다른 더미로 신고하세요."
            ErrorCode.QUIZ_COMMENT_ALREADY_REPORTED -> "이 더미는 이 댓글을 이미 신고했습니다. 다른 더미를 고르세요."
            ErrorCode.QUIZ_COMMENT_NOT_OPEN, ErrorCode.QUIZ_COMMENT_NOT_PARTICIPANT ->
                "신고하는 더미가 이 댓글의 퀴즈셋을 끝까지 풀었는지 더미 관리에서 확인하세요."
            else -> return this
        }
        return WarnException(errorCode, "$message $hint")
    }
}
