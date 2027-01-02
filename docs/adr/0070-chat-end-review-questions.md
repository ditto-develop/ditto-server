# ADR 0070 — 1:1 평가 문항은 평가를 열 때 정해 평가에 새기고, 답에도 버전을 남긴다

- 상태: Accepted (2027-01-02)
- 근거: discussion (1월 실험 B 기획서, be-req)

## Context

1:1 대화를 그만둔 이유와 대화를 더 이어가고 싶었는지를 알아보려고 평가 1번 문항을 방이 끝난 방식에 따라 바꾼다.

- 방에는 끝난 사유(`ChatEndReason`)만 있고 누가 나갔는지는 없다. 나간 사람은 그때 남긴 SYSTEM 메시지의 보낸 사람으로만 알 수 있다.
- 평가에는 마감이 없어서 실험을 켜거나 끈 뒤에도 그 전에 열린 평가가 계속 제출된다.
- 앱은 배포 전에 열어 둔 화면에서 기존 문항으로 답을 보낼 수 있다.

## Decision

- 문항 버전(`question_version`)과 종료 유형(`end_type`)을 **평가를 여는 순간** 정해 `member_review`에 저장한다. 버전은 기능 플래그 `CHAT_END_REVIEW`가 켜져 있고 1:1 평가일 때만 2다. 조회할 때마다 플래그를 보지 않는다.
- 종료 유형은 플래그와 상관없이 1:1 평가마다 남긴다. 평가를 쓰는 사람 기준이라 같은 방에서도 나간 사람은 `SELF_LEFT`, 남은 사람은 `PARTNER_LEFT`다. 나간 기록이 없으면 `UNKNOWN`이고 기존 문항으로 묻는다.
- 직접 나간 사람에게는 나간 이유(`ExitReason`)가 만남 상태를 **대체**한다. `NO_REPLY`와 `CONTACT_EXCHANGED`는 두 enum에 다 있지만 다른 질문의 답이라 서로 옮기지 않는다.
- 답(`review_answer`)에도 버전을 따로 남긴다. 버전 없이 온 답은 어느 평가든 기존 문항의 답으로 받고, 실험 통계에서는 답하지 않은 것으로 센다.
- 묻지 않은 문항의 값이 오면 거부한다(`INVALID_REVIEW_ANSWER`).

조회할 때 방과 메시지를 읽어 종료 유형을 계산하는 방법도 있었다. 문항과 통계가 서로 다른 시점의 값을 볼 수 있고 목록 조회마다 메시지 테이블을 읽어야 해서 쓰지 않았다.

## Consequences

- 얻음: 한 방의 두 사람이 같은 버전의 문항을 받고, 플래그를 꺼도 이미 열린 평가의 문항이 바뀌지 않는다.
- 얻음: FE는 `questionVersion`이 없으면 기존 화면을 그리므로 서버와 FE를 어느 쪽부터 배포해도 된다. 실험은 플래그를 켤 때 시작한다.
- 비용: 만남 상태가 없는 확정 답이 생긴다. `meeting_status`를 읽는 곳은 null을 처리해야 한다. 프로필의 만남 횟수(`MET`)와 어드민의 친해진 정도에는 직접 나간 사람의 답이 들어가지 않는다.
- 비용: 문항을 또 바꾸면 버전을 올리고 `MemberReview.validateAnswers`와 통계 조건을 함께 고쳐야 한다.
- 배포 순서: 운영 DB에 마이그레이션을 먼저 실행한다(ddl-auto=validate).

## Links

- [ADR 0011](0011-review-progress-and-answer-split.md) — 평가와 답의 분리
- [ADR 0051](0051-server-feature-flags.md) — 기능 플래그
- [ADR 0059](0059-secret-round-after-chat-room-ended.md) — 방이 끝난 사람의 시크릿 라운드 재진입
- 핵심 파일: `api/.../review/service/EndedChatRoomLoader.kt`(나간 사람 찾기), `domain/.../review/entity/MemberReview.kt`(문항 검증), `api/.../admin/stats/RoomEndedMemberFunnel.kt`(중간 이탈자의 재성사)
