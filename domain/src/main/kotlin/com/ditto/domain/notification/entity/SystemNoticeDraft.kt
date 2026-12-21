package com.ditto.domain.notification.entity

/** 어드민이 폼에 넣은 공지 내용 그대로. 정규화와 검증은 SystemNotice.create 가 한다. */
data class SystemNoticeDraft(
    val title: String,
    val body: String?,
    val deepLink: String?,
)
