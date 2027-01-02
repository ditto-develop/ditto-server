package com.ditto.domain.chat.entity

/**
 * 메시지 본문에서 회원을 언급한 자리. [start]는 `@`의 위치이고 [end]는 닉네임 바로 다음 위치다.
 * 위치는 UTF-16 단위라 앱(JavaScript)의 문자열 위치와 같다.
 */
data class ChatMention(
    val memberId: Long,
    val start: Int,
    val end: Int,
) {
    companion object {
        /** 메시지 하나에 저장하는 언급 상한. `mentions` 컬럼 길이가 이 값에 맞춰져 있다. */
        const val MAX_PER_MESSAGE = 20
    }
}
