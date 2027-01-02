package com.ditto.domain.review.entity

/**
 * 1:1 방이 끝난 방식. **평가를 쓰는 사람 기준**이라 같은 방에서도 나간 사람은 [SELF_LEFT], 남은 사람은 [PARTNER_LEFT] 다.
 * 방 기준 사유(`ChatEndReason`)는 누가 나갔는지를 담지 않아 따로 둔다.
 *
 * 값 추가만 허용하며, 이미 배포된 값의 이름 변경·삭제는 금지한다.
 */
enum class ChatEndType(val description: String) {
    EXPIRED("시간 만료"),
    SELF_LEFT("직접 나감"),
    PARTNER_LEFT("상대가 나감"),

    /** 사용자가 끝낸 방인데 나간 사람을 알 수 없다. 기존 문항으로 묻는다. */
    UNKNOWN("확인 불가"),
}
