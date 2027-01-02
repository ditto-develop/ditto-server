# review 도메인

평가(사용자 화면 용어) / review(코드·DB·API 용어). 채팅이 끝나면 참여자별로 열리고, 대상 회원 한 명씩 답변을 확정한다.
현재 범위는 데이터 모델·생성, 미완료 목록 조회·대상별 제출, **채팅 종료 연동(1:1·그룹)**까지 — 신뢰도·노쇼·공개 집계는 후속 이슈다.

## 용어

- `MemberReview`(진행 단위 — 한 회원 × 한 채팅 종료 건), `ReviewAnswer`(그 안의 평가 대상 한 명에 대한 응답).
- `ReviewProgressStatus`(진행 상태 — `NOT_STARTED`/`IN_PROGRESS`/`COMPLETED`), `MeetingStatus`(평가 1번 문항 "많이 친해졌나요?"의 답 enum. 이름은 오프라인 만남 문항 시절 그대로이고, API 필드 `meetingStatus`·DB 컬럼 `meeting_status`와 맞춰 바꾸지 않는다. `Gender`처럼 enum 이름을 그대로 주고받는다).
- `ChatEndType`(1:1 방이 끝난 방식. 평가를 쓰는 사람 기준이라 `ChatEndReason`과 다르다), `ExitReason`(직접 나간 사람이 고르는 이유. 그 사람에게는 `MeetingStatus` 대신 묻는다).
- `EndedChatRoom`(채팅 종료 트랙이 넘기는 입력 계약 — `api/review/dto/`).
- `EndedChatReviewOpener`(끝난 채팅으로 평가를 여는 어댑터 — `api/review/service/`).
- `RematchPairCreator`(그룹 종료 시 참여자 쌍을 만드는 협력자 — 같은 패키지).

## 명명 예약 규칙

**단독 `Review` 클래스는 금지한다.** 기존 신고 **검토**(`AdminReportReviewService`, `MemberReportStatus`, `REPORT_ALREADY_REVIEWED`)가 이미 review라는 말을 쓰고 있어 충돌한다.
진행 단위는 `MemberReview`, 개별 응답은 `ReviewAnswer`를 쓴다. "묶음 → 개별 응답" 구조는 기존 `Quiz` → `QuizAnswer` 선례를 따른 것이다.

**API 표면도 엔티티 이름을 그대로 쓴다** — 경로 `/api/v1/member-reviews`, 응답 필드 `reviewId`·`matchType`·`matchId`. 계획서는 "리뷰 과제"(`review-tasks`, `taskId`, `sourceType`/`sourceId`)로 적혀 있으나, 새 어휘(`task`)를 늘리지 않고 엔티티·컬럼과 한 이름으로 맞추는 쪽을 택했다(2026-07-29). 같은 개념을 채팅 API가 `sourceType`으로 부르는 것과 갈리는 비용은 감수한다.

## 불변식

- 진행 단위는 `(chat_room_id, author_member_id)` 유일 — 동일 종료 이벤트를 재처리해도 중복 생성되지 않는다. `MemberReviewService.createReviews`가 기존 건을 먼저 찾아 반환하고, DB 유일키가 최후 방어선이다.
- 평가 대상은 종료 시점 참여자 명단(`EndedChatRoom.participantIds`)에서 **자기 자신을 뺀** 회원들이다. 명단은 최초 멤버 전원이라 중간에 나간 사람도 평가하고 평가받는다([ADR 0037](../adr/0037-group-review-roster-includes-leavers.md)). 그래서 인원 미달로 해체된 방도 평가가 열린다.
- 평가는 방이 끝날 때 전원에게 열리지만, **열린 그룹 방에서 나간 사람은 나가는 순간 그 사람 몫이 먼저 열린다**(`EndedChatReviewOpener.openForLeaver`, 평가 가능 시각 = 나간 시각). 그 사람이 낀 재매칭 쌍도 그때 만든다. 방이 끝날 때는 이미 있는 평가와 쌍을 건너뛴다. 개방 전에 나간 사람은 방이 끝날 때 받는다.
- 먼저 열린 나간 사람이 재매칭을 원해도, 상대에게 아직 평가지가 없으면 신청 알림(`REMATCH_REQUESTED`)을 보내지 않는다. 눌러도 수락할 화면이 없기 때문이다. 방이 끝나 평가가 열릴 때 `RematchNotifier.notifyWaitingRequestsFor`가 대기 중인 쌍의 신청을 보낸다. 종료 직후 평가 열기가 실패했으면 누락 복구가 평가를 연 주기에 보낸다. 이때도 받는 사람에게 평가지가 있어야 보낸다.
- 누락 복구(`findEndedChatRoomIdsWithoutReview`)는 자기 평가지(작성자가 그 멤버인 `member_review`)가 아직 없는 멤버가 있는 끝난 방을 찾는다. 제출 여부는 보지 않는다. 나간 사람 평가가 먼저 있어도 나머지가 빠진 방을 놓치지 않기 위해서다.
- 참여자가 2명 미만이면 평가를 열 수 없다 (`INVALID_REVIEW_TARGET`) — 자기 자신이 빠지므로 대상이 0명이 된다.
- 응답 여부는 `answered_at` 하나로 표현한다(`NULL`이면 미응답). 대상별 제출이 최종 확정이라 상태가 둘뿐이고, 별도 상태 컬럼을 두면 같은 사실이 두 곳에 저장돼 어긋난다.
- 대상별 제출은 **최종**이다 — 이미 확정한 대상에 다른 내용으로 답하면 `REVIEW_ANSWER_NOT_MODIFIABLE`로 거부한다(수정 시도와 "이미 답한 상태"를 코드로 구분한다). 수정·임시 저장 단계는 없다.
- **같은 내용의 재전송은 성공으로 되돌려준다**(멱등) — 네트워크 재시도로 사용자가 막히지 않게 한다. 비교 단위는 `ReviewAnswerContent`(1번 문항 답·지속 의향·별점·정규화된 코멘트·문항 버전)이며, **그룹 평가는 재매칭 의사까지 함께 비교한다** — 의사만 바꾼 재제출이 조용히 성공하면 사용자가 거절했다고 믿는 상대와 성사될 수 있다.
- 값 검증(별점 범위·코멘트 길이)은 재제출 분기보다 **먼저** 끝낸다 — 최초 제출과 재제출이 같은 오류로 답해야 한다.
- 이미 성사된 뒤의 재전송은 성사 결과를 **다시** 돌려준다 — 성사 응답이 유실됐을 수 있고, 성사는 양쪽이 모두 선택했다는 뜻이라 상대의 선택이 새로 드러나지 않는다.
- 제출은 평가 행을 잠근 뒤 진행한다 — 같은 평가에 겹친 제출(더블 탭·클라이언트 재시도·API 직접 호출)을 직렬화해 진행률·완료 전이가 유실되지 않게 한다. 겹친 요청은 서로의 커밋 전 상태를 보므로 멱등 판정만으로는 막히지 않고, 잠금이 순서를 만들어야 뒤 요청이 최신 상태를 보고 멱등 경로로 빠진다. 그룹 평가는 재매칭 행까지 잠그며 순서는 **평가 → 재매칭**으로 고정한다([ADR 0011](../adr/0011-rematch-pessimistic-lock.md)).
- 재매칭 반영은 `RematchSubmitter`가 맡는다 — 리뷰 서비스가 쌍 정규화 규칙과 재매칭 리포지토리를 직접 알지 않게 한다(`MatchAccessChecker`와 같은 결).
- 재매칭 의사는 **그룹 평가에만** 있다. 1:1 평가에 실려 오면 계약 위반으로 거부하고, 그룹 평가에 빠져 있어도 거부한다.
- 제출 응답의 재매칭 결과(`rematch`)는 **이번 제출로 상호 성사된 경우에만** 채운다. 상대의 선택 자체는 목록 조회의 `targets[].counterpartWantsRematch`로 본다(신청/수락 모델, [ADR 0031](../adr/0031-rematch-request-visible-to-counterpart.md)). 제출 커밋 뒤 컨트롤러가 `RematchNotifier`로 신청·거절 알림을 남긴다.
- 남의 평가에 대한 제출은 "권한 없음"이 아니라 `REVIEW_NOT_FOUND`로 답한다 — 존재 여부 자체를 알려주지 않는다.
- 별점은 1~5 정수(`INVALID_REVIEW_ANSWER`), 코멘트는 공백 제거 후 `null` 정규화 + 최대 50자.
- 추천 태그는 두지 않는다 — 자유 코멘트만 받는다.
- `match_type`·`match_id`는 `chat_room`의 `(source_type, source_id)`와 같은 값이다. 조회마다 채팅방을 조인하지 않으려고 복사해 두며, 양쪽 다 생성 후 불변이라 어긋나지 않는다.
- 화면 노출 순서는 생성 순서와 같아 별도 순서 컬럼 없이 `id` 정렬로 처리한다.
- **받은 평가 집계의 공개 기준은 3건**이며(`MemberRatingService.PUBLIC_THRESHOLD`), 미달이면 총 건수만 내려간다. 내 프로필(`/users/me/ratings`)과 타인 프로필(`/users/{id}/ratings`)이 같은 집계를 쓰고, `PublicProfileResponse.rating`도 같은 기준으로 채운다. 평균 별점은 소수 1자리로 반올림(HALF_UP)해 내리고, 별 아이콘 개수는 FE가 이 값으로 정한다(#239). 코멘트 목록(`ratings`)은 코멘트가 있는 평가만 최신순 최대 3건이다(`VISIBLE_COMMENT_COUNT`). 화면이 그만큼만 보여 주므로 나머지 코멘트는 내려보내지 않는다. 집계와 만남 횟수는 **끝난 방(`ENDED`)의 평가만** 센다. 열린 방에서 나간 사람이 먼저 쓴 평가가 대화 중에 상대 프로필에 드러나지 않게 하기 위해서다. 타인 조회의 열람 권한은 공개 프로필과 같고(차단 아님), **관계에 따라 공개 범위가 둘로 갈린다** — 매칭 성사·같은 그룹 채팅 참여는 코멘트·노쇼까지 전체를, 이번 주 매칭 후보(성사 전)는 평균·건수까지만 본다(`noShowCount=null`, `ratings=[]`). 배경·감수한 프라이버시 비용: [ADR 0020](../adr/0020-peer-profile-answer-match-summary.md), [ADR 0029](../adr/0029-peer-profile-candidate-summary-tier.md).
- **조회는 작성자 본인 것만 돌려준다.** 응답의 답변 값(`meetingStatus`·`rating`·`comment`·`answeredAt`)은 전부 요청자의 `member_review` 밑 행에서 오므로, 상대가 나를 어떻게 평가했는지는 이 조회로 나가지 않는다. 누가 어떤 평가를 썼는지 보여 주는 곳은 어드민 회원 화면(`/admin/members/{id}`)뿐이다([ADR 0069](../adr/0069-admin-member-review-originals.md)).
- 미완료 목록 정렬은 `availableAt` 오래된 순이며, 같은 주의 채팅들이 같은 시각에 닫혀 값이 겹칠 수 있어 `id`로 순서를 고정한다.
- "미완료"는 `COMPLETED가 아님`이며, 이 판정은 조회 쿼리(`findPendingByAuthorOldestFirst`·리마인드용 `findPendingAvailableBetween`)에만 둔다 — 서비스나 호출부에서 상태를 나열하지 않는다.
- **평가에는 마감이 없다.** 월요일의 평가 리마인드(`REVIEW_REMINDER`, [notification](notification.md))는 최근 7일 안에 열린 미완료 평가에 한 번 독촉할 뿐이고 제출은 계속 열려 있다.
- 오프라인 만남을 유도하지 않기로 해서(#413) 평가 화면은 `MET`·`CONTACT_EXCHANGED`·`CHAT_ONLY`·`NO_REPLY`만 보낸다. `APPOINTMENT_MADE`·`NO_SHOW`는 쌓인 응답이 있어 enum에 남기고, 서버도 계속 받는다. `NO_SHOW`는 노쇼 신호일 뿐이고 이 값 하나로 제재하지 않는다. 운영자가 확정한 사건만 누적 대상이다. `NO_REPLY`는 노쇼가 아니라 `noShowCount`에 넣지 않으므로, 새 평가 화면에서는 `noShowCount`가 늘지 않는다. 그래서 FE는 프로필 노쇼 표시를 숨긴다(ditto-fe#52). 어드민 통계·QA 화면에는 옛 두 값이 "(옛 문항)"으로 보인다.

## 1:1 종료 유형별 문항 ([ADR 0070](../adr/0070-chat-end-review-questions.md))

기능 플래그 `CHAT_END_REVIEW`를 켠 뒤에 열린 1:1 평가는 문항 버전 2다. 켜기 전에 열린 평가와 그룹 평가는 기존 문항이다.

| `endType` | 1번 문항 | 추가 문항 |
|---|---|---|
| `SELF_LEFT` | 나간 이유(`exitReason`) | 없음 |
| `EXPIRED` | 만남 상태 | 답이 `CHAT_ONLY`면 지속 의향(`wantsToContinue`) |
| `PARTNER_LEFT`, `UNKNOWN` | 만남 상태 | 없음 |

- 버전과 종료 유형은 평가를 열 때 정하고 바꾸지 않는다. 종료 유형은 플래그가 꺼져 있어도 1:1 평가마다 남는다.
- 나간 사람은 방의 SYSTEM 메시지 보낸 사람으로 안다. 1:1 방의 SYSTEM 메시지는 나갈 때 한 번 남는 것뿐이다. **1:1 방에 다른 SYSTEM 메시지를 추가하면 `EndedChatRoomLoader.findPersonalRoomLeaverIdByRoomId`도 함께 고쳐야 한다.**
- 버전 없이 온 답은 옛 앱이 기존 문항으로 낸 것이라 어느 평가든 받는다. 실험 통계에서는 답하지 않은 것으로 센다.
- `wantsToContinue`는 `false`도 답이다. 상대가 어떻게 답했는지는 어떤 API로도 나가지 않는다.
- 확정된 답이라도 `meeting_status`가 비어 있을 수 있다. 답했는지는 `answered_at`으로만 판정한다.

## 채팅 종료 연동

- 채팅 쪽은 평가를 알지 않는다(`ChatRoomEndService`). `EndedChatReviewOpener`가 언제 열지와 실패 격리를 맡고, 종료 결과를 `EndedChatRoom`으로 조립하는 일은 `EndedChatRoomLoader`가 맡는다.
- **평가를 여는 방 유형은 `MemberReview.REVIEWABLE_MATCH_TYPES` 한 곳에서 정한다**(`PERSONAL`·`GROUP`). **재매칭 채팅은 평가를 열지 않는다** — 이미 서로를 원해서 만난 자리라 다시 평가를 받지 않는다. 조립하는 쪽과 누락 복구 조회가 **같은 값을 봐야 한다**: 갈라지면 평가가 열리지 않는 방이 영원히 "평가 없음"으로 남아 복구 배치 앞자리를 점유하고, 그 뒤에 끝난 방이 복구되지 못한다(아래 한계와 같은 메커니즘인데 이쪽은 정상 동작으로 매주 쌓인다).
  - 부수 효과: 재매칭 상대의 노쇼·별점이 집계에 쌓이지 않는다. `T1`(신뢰도) 노쇼 감점과 `P1` 공개 평균 별점이 재매칭 만남을 보지 못하므로 그 트랙 착수 시 다시 판단한다.
- **채팅 종료와 평가 생성을 한 트랜잭션으로 묶지 않는다.** 평가 생성 실패가 채팅 종료를 되돌리면 사용자가 나가기를 눌렀는데 실패한다. 계약은 **at-least-once** — 종료는 확정되고 평가는 곧 열린다.
  - **즉시**: 만료 마감·사용자 종료 직후 `openFor`가 연다. Figma가 "시간 만료: 자동 마감, 평가 화면으로 이동"이라 종료하자마자 평가가 보여야 한다.
  - **복구**: `openMissing`이 "끝났는데 평가가 없는 방"을 anti-join 으로 찾아 매 주기 줍는다. 즉시 생성이 실패했거나 그 사이 앱이 죽은 경우를 위한 것이며, `createReviews`가 멱등이라 중복 생성은 없다. 한 번에 처리할 양은 끊는다(장애 후 밀린 물량이 한 호출을 오래 잡지 않게).
  - **한계 — 열 수 없는 방이 배치를 막는다.** 이 조회는 "아직 못 만든 방"과 "영영 만들 수 없는 방"을 구분하지 못한다. 시도했다는 사실을 어디에도 남기지 않기 때문이다. 원본 퀴즈셋이 사라진 방(#130)처럼 열 수 없는 방이 배치 크기만큼 쌓이면 `ended_at` 오름차순에서 앞자리를 영구 점유하고, 그 뒤에 끝난 방은 복구 대상에 들어오지 못한다. 신호는 `"대상 N건 중 0건 열림"` 로그뿐이다. **안전망을 두껍게 하기보다 입구를 막는 쪽을 먼저 택했다** — 퀴즈셋을 지우는 일 자체가 그 주 매칭·평가까지 고아로 만드는 사고라서다. 시도 횟수를 기록해 배치에서 빼는 보강은 운영 데이터를 보고 결정한다.
- `quizSetId`·`weekStartedOn`은 `chat_room`에 없어 **원본 매칭을 타고 채운다** — `chat_room.source_id` → `PersonalMatch.quizSetId` → `QuizSet.weekStartedOn`. 방이 여럿이면 일괄 조회해 N+1을 피한다.
- 원본 매칭이 사라졌거나 종료 시각이 없는 방은 **건너뛰고 로그만 남긴다.** 거기서 터뜨리면 같은 배치의 정상 방까지 막힌다. 원본이 사라지는 경로(탈퇴 hard delete)는 `D1`에서 다룬다.
- **그룹은 평가보다 재매칭 쌍을 먼저 만든다**(`RematchPairCreator`). 그 순서여야 하는 이유와 쌍을 멱등하게 만드는 방법은 [rematch 도메인](rematch.md)에 있다. 중간에 실패해 "쌍만 있고 평가 없음"으로 남는 것은 무해하다 — 쌍은 평가 없이 쓰이지 않고, 다음 복구 주기가 평가를 열면서 이미 있는 쌍을 건너뛴다.
- `quizSetId`의 출처가 유형별로 갈린다(`PERSONAL`→`personal_match`, `GROUP`→`group_match`). 그 차이는 `EndedChatRoomLoader`가 흡수하고, 평가를 여는 쪽은 유형을 신경 쓰지 않는다.

## 상태 전이

```
NOT_STARTED → IN_PROGRESS → COMPLETED   (대상 응답이 확정될 때마다)
```

- 전이는 `MemberReview.recordAnswer(hasRemainingTarget, answeredAt)`가 수행한다. 남은 대상이 있으면 `IN_PROGRESS`, 마지막 대상이 확정되면 `COMPLETED` + `completed_at` 기록.
- **별도 전체 완료 API는 없다** — 마지막 대상 제출이 자동 완료시킨다.
- 대상이 하나뿐인 1:1은 첫 제출로 바로 `COMPLETED`가 된다.
- `status`는 자식 응답 수를 매번 집계하지 않고 목록 조회에서 바로 읽기 위한 **의도적 비정규화**다. `status`와 `completed_at`이 함께 움직여야 하므로 갱신은 `recordAnswer` 한 곳으로만 한다.

## 핵심 파일

- 엔티티: `domain/src/main/kotlin/com/ditto/domain/review/entity/`
- 리포지토리: `domain/src/main/kotlin/com/ditto/domain/review/repository/`
- API·서비스: `api/src/main/kotlin/com/ditto/api/review/` (종료 연동은 `service/EndedChatReviewOpener`, 입력 조립은 `service/EndedChatRoomLoader`)
- 마이그레이션: `domain/db/V20260726221757_리뷰 테이블 추가.sql`, `domain/db/V20270102161138_1대1 종료 평가 문항 컬럼 추가.sql`
- 설계 배경: [ADR 0011](../adr/0011-review-progress-and-answer-split.md)
