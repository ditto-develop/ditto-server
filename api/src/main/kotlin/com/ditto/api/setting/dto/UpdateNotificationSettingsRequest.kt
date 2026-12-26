package com.ditto.api.setting.dto

import com.ditto.domain.member.entity.NotificationSettingChanges

/**
 * 알림 설정 부분 패치. **null = 변경 없음**이다 —
 * 화면은 토글 하나를 누를 때마다 그 항목만 보낸다.
 */
data class UpdateNotificationSettingsRequest(
    val matching: Boolean? = null,
    val chat: Boolean? = null,
    val marketing: Boolean? = null,
    val commentReply: Boolean? = null,
) {
    fun toChanges() = NotificationSettingChanges(
        matching = matching,
        chat = chat,
        marketing = marketing,
        commentReply = commentReply,
    )
}
