package com.ditto.domain.review.entity

/**
 * 평가 대상과 얼마나 친해졌는지. 응답 시 필수로 하나를 고른다.
 *
 * `Gender`·`ChatMessageType`처럼 **enum 이름을 그대로 주고받는다** — 별도 `code`를 두지 않아
 * DTO가 문자열을 받아 다시 매핑하는 단계가 없다. [description]은 평가 화면 문구다.
 *
 * [NO_SHOW]는 노쇼 **신호**로만 보존한다 — 이 값 하나로 제재를 집행하지 않고,
 * 운영자가 확정한 노쇼 사건만 누적 대상이 된다.
 *
 * 오프라인 만남을 유도하지 않기로 하면서(#413) 평가 화면은 [APPOINTMENT_MADE]·[NO_SHOW] 대신
 * [CONTACT_EXCHANGED]·[NO_REPLY]를 보여 준다. 옛 두 값은 쌓인 응답 때문에 남긴다.
 * 순서는 어드민 통계·QA 화면의 표시 순서다.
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
    APPOINTMENT_MADE("약속 잡았어요"),
    NO_SHOW("노쇼 당했어요"),
}
