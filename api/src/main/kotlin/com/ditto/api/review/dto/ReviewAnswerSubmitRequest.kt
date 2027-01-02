package com.ditto.api.review.dto

import com.ditto.domain.review.entity.ExitReason
import com.ditto.domain.review.entity.MeetingStatus

/**
 * 대상 한 명에 대한 **최종 제출**. 수정·임시 저장 단계는 없다.
 *
 * 1번 문항은 평가마다 다르다. 어떤 값이 필수인지는 `MemberReview.validateAnswers` 가 정한다.
 *
 * @property meetingStatus 1번 문항 답. 직접 나간 1:1 평가(문항 버전 2)에서만 뺀다. 평가 화면은 `MET` / `CONTACT_EXCHANGED` / `CHAT_ONLY` / `NO_REPLY` 만 보내고, 옛 값 `APPOINTMENT_MADE` / `NO_SHOW` 도 받는다
 * @property rating 1~5 정수
 * @property comment 선택. 공백만 보내면 미입력으로 정규화된다
 * @property wantsOneToOneRematch 그룹 평가에서만 필수 — 1:1 평가에는 재매칭 개념이 없어 보내면 거부한다
 * @property questionVersion 답한 문항 버전. 목록 조회에서 받은 값을 그대로 보낸다. 기존 문항으로 답했으면 뺀다
 * @property exitReason 직접 나간 이유. 문항 버전 2, 종료 유형 `SELF_LEFT` 에서 필수
 * @property wantsToContinue 대화를 더 이어가고 싶었는지. 문항 버전 2, 종료 유형 `EXPIRED`, 답이 `CHAT_ONLY` 일 때 필수
 */
data class ReviewAnswerSubmitRequest(
    val meetingStatus: MeetingStatus? = null,
    val rating: Int,
    val comment: String? = null,
    val wantsOneToOneRematch: Boolean? = null,
    val questionVersion: Int? = null,
    val exitReason: ExitReason? = null,
    val wantsToContinue: Boolean? = null,
)
