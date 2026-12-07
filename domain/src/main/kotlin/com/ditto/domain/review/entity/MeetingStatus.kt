package com.ditto.domain.review.entity

/**
 * 평가 1번 문항(많이 친해졌나요?)의 답. 응답 시 필수로 하나를 고른다.
 * 이름은 오프라인 만남 문항 시절 그대로다. API 필드·DB 컬럼 이름과 맞춰 두려고 바꾸지 않는다.
 *
 * `Gender`·`ChatMessageType`처럼 enum 이름을 그대로 주고받아 별도 `code`가 없다.
 * [description]과 선언 순서는 어드민 통계·QA 화면에 쓴다. 앱 평가 화면 문구는 FE가 따로 둔다.
 *
 * [APPOINTMENT_MADE]·[NO_SHOW]는 옛 문항 값이라 평가 화면이 더 보내지 않지만, 쌓인 응답이 있어 남긴다.
 * [NO_SHOW]는 노쇼 신호일 뿐이고 이 값만으로 제재하지 않는다.
 *
 * 값 추가만 허용하며, 이미 배포된 값의 이름 변경·삭제는 금지한다.
 */
enum class MeetingStatus(
    val description: String,
) {
    MET("만났어요"),
    CONTACT_EXCHANGED("연락처 교환했어요"),
    CHAT_ONLY("채팅만 했어요"),
    NO_REPLY("답장이 없었어요"),
    APPOINTMENT_MADE("약속 잡았어요 (옛 문항)"),
    NO_SHOW("노쇼 당했어요 (옛 문항)"),
}
