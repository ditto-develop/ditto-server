package com.ditto.api.admin.notice

import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException

/**
 * 공지 폼에서 고르는 이동할 곳. 고정 링크가 없는 항목이 직접 입력이다.
 * 앱 경로는 같은 화면으로 가는 알림의 deepLink 와 같아야 한다(SystemNoticeLinkOptionTest).
 */
enum class SystemNoticeLinkOption(val label: String, val fixedLink: String?) {
    NOTICE_BOARD("공지사항 목록 (노션)", "https://absorbed-platypus-f50.notion.site/3fc6d9645e8b8089b7a2dc0ba9121ae8"),
    CURRENT_QUIZ("이번 주 퀴즈", "/quiz/current/"),
    ONE_TO_ONE_MATCHING("1:1 매칭", "/matching/"),
    GROUP_MATCHING("그룹 매칭", "/matching/group/"),
    CHAT_LIST("채팅 목록", "/chat/"),
    CUSTOM("직접 입력", null),
    ;

    fun pickDeepLink(customLink: String?): String {
        if (fixedLink != null) {
            return fixedLink
        }
        return customLink?.takeIf { it.isNotBlank() }
            ?: throw WarnException(ErrorCode.BAD_REQUEST, "직접 입력할 링크를 넣으세요.")
    }

    companion object {
        /** 발송 이력에서 고정 링크를 이름으로 보여 주려고 쓴다. */
        fun labelByFixedLink(): Map<String, String> =
            entries.mapNotNull { option -> option.fixedLink?.let { it to option.label } }.toMap()
    }
}
