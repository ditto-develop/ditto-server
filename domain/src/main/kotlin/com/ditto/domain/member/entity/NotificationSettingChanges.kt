package com.ditto.domain.member.entity

data class NotificationSettingChanges(
    val matching: Boolean? = null,
    val chat: Boolean? = null,
    val marketing: Boolean? = null,
    val commentReply: Boolean? = null,
)
