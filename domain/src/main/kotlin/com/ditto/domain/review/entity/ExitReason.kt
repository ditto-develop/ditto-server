package com.ditto.domain.review.entity

/**
 * 1:1 방을 직접 나간 사람이 고르는 이유. 그 사람에게는 [MeetingStatus] 대신 이것을 묻는다.
 * [NO_REPLY]·[CONTACT_EXCHANGED] 는 [MeetingStatus] 와 이름이 같지만 다른 질문의 답이라 서로 옮기거나 합산하지 않는다.
 *
 * [description]과 선언 순서는 어드민 통계·QA 화면에 쓴다. 앱 평가 화면 문구는 FE가 따로 둔다.
 * 값 추가만 허용하며, 이미 배포된 값의 이름 변경·삭제는 금지한다.
 */
enum class ExitReason(val description: String) {
    NO_REPLY("상대방의 답장이 없었어요"),
    NOT_COMPATIBLE("상대방과 잘 맞지 않았어요"),
    NO_TOPIC("대화할 소재가 부족했어요"),
    CONTACT_EXCHANGED("이미 연락처를 교환했어요"),
    OTHER("기타"),
}
