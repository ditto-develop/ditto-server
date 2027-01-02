# ADR 0059 — 성사 방이 끝난 사람은 그 뒤 시크릿 라운드에 다시 넣는다

- 상태: Accepted (2026-12-02)
- 근거: 이슈 #405

## Context

1:1은 한 사람이 퀴즈셋당 하나만 성사됐다(#235, [ADR 0035](0035-personal-match-member-row-lock.md)). 시크릿 매칭 라운드도 1:1 성사가 있는 사람을 풀에서 뺐다([ADR 0054](0054-secret-matching-round.md)). 그룹 완주자는 수락한 그룹이 성사되면 채팅방을 나갔어도 1:1 을 풀 수 없었다([ADR 0055](0055-group-finisher-one-to-one-by-group-response.md)).

그래서 목요일에 성사된 방을 나왔거나 상대가 나갔거나 그룹 방이 해체된 사람은, 주말 시크릿 라운드가 남아 있어도 그 주에 다시 만날 기회가 없었다. 시크릿 매칭은 이런 사람에게도 기회를 주려고 한다.

남은 목요일 후보와 바로 다시 성사되게 하면 방을 나와 다른 후보로 옮겨 가는 일(방 갈아타기)이 반복될 수 있다.

## Decision

- **1:1 성사는 "끝나지 않은 성사 방이 있는지"로 판단한다**(`OneToOneMatchState`: 방에 있음 `InRoom` / 방이 모두 끝남 `RoomEnded`). 방이 아직 없는 성사도 끝나지 않은 것으로 본다. 끝나지 않은 방은 여전히 한 사람에 하나다.
- **방이 끝난 사람은 방이 끝난 뒤 시작한 시크릿 라운드의 후보하고만 다시 성사된다.** 판단은 `endedAt < roundStartsAt` 하나이고, 정규 후보와 끝나기 전 라운드의 후보는 다시 성사되지 않는다. 방을 갈아타지 못하게 하려는 것이다. 다시 성사되는 횟수는 제한하지 않는다.
- 같은 판단을 라운드 풀(`OneToOneExclusionPolicy`), 신청·수락(`ALREADY_MATCHED` 5003 / `COUNTERPART_ALREADY_MATCHED` 5010), 후보 목록(`GET /api/v1/matches/1on1`에서 서버가 뺀다), 홈 카드(`SecretMatchingCard`)에 쓴다.
- 매칭 현황의 `hasAcceptedMatch`·`acceptedMatchUserId`는 방이 끝나지 않은 성사만 본다. 방이 끝나면 앱은 후보 화면으로 돌아간다.
- 그룹은 성사된 그룹의 방을 나왔거나 방이 해체되면 `LEFT_GROUP`이 되고 1:1 을 바로 풀 수 있다. 그룹 화면(`groupJoined`)은 그대로 성사로 보여 준다.
- 토 20:00 라운드 정각이나 그 뒤에 방이 끝났으면 들어갈 라운드가 없어서 홈 카드는 `NONE`이다.
- `SECRET_MATCHING` 플래그가 꺼져 있으면 1:1 성사는 방이 끝나도 `InRoom`으로 봐서 이 결정 전과 같다. 그룹 `LEFT_GROUP`은 플래그와 상관없지만, 쓰는 곳(퀴즈 제출·홈 카드)이 플래그가 꺼져 있으면 시크릿 매칭을 열지 않아 동작은 같다.
- 사용자 종료·나가기 시각(`ended_at`·`left_at`)은 서버 시각으로 찍는다. 라운드 판단과 같은 시계를 써야 QA 가 시각 오버라이드로 시각을 옮겨도 라운드 앞뒤가 맞는다.

## Consequences

- 얻음: 성사됐다가 대화가 끝난 사람도 남은 시크릿 라운드에 들어간다.
- 비용: 한 퀴즈셋에서 한 사람의 `ACCEPTED`가 여럿일 수 있다. "ACCEPTED 하나 = 성사 상태"를 전제하던 조회는 모두 `OneToOneMatchStateReader`로 옮겼다. 어드민 통계는 정규 성사와 시크릿 성사 쌍을 따로 세서, 다시 성사된 쌍은 시크릿 쌍 수에 한 번 들어간다.
- 비용: 종료·나가기 시각이 서버 시각이 되면서 dev 에서는 나간 사람의 평가 열기와 방 종료로 닫히는 투표 마감도 오버라이드를 따른다. 운영은 오버라이드가 꺼져 있어 바뀌는 것이 없다. 이 변경 전에 끝난 방은 실제 시각으로 남아 있다.
- 비용: 홈 카드는 내 쪽 방이 끝난 시각만 본다. 시크릿 후보가 라운드 뒤에 다른 사람과 성사됐다가 방이 끝나면 그 후보는 목록에서 빠져서, `SECRET_RESULT` 카드인데 목록이 빌 수 있다. 드물어서 감수한다. → 2027-01-02 해소(#444): 홈 카드도 목록에 보이는 후보만 센다(`VisibleMatchCandidateReader`).

## Links

- 핵심 파일: `api/.../match/OneToOneMatchState.kt`(규칙), `api/.../match/service/OneToOneMatchStateReader.kt`(상태 조회), `OneToOneExclusionPolicy.kt`(라운드 풀), `PersonalMatchService.kt`, `MatchCandidateService.kt`, `MatchingStatusService.kt`, `SecretMatchingCard.kt`, `GroupMatchingStatus.kt`, `GroupMatchingStatusReader.kt`(`LEFT_GROUP` 판단), `ChatController.kt`(종료·나가기 시각).
- 관련 ADR: [0035](0035-personal-match-member-row-lock.md)(1:1 성사 하나, 이 ADR이 "열린 방 하나"로 바꿈), [0054](0054-secret-matching-round.md)(시크릿 라운드 풀), [0055](0055-group-finisher-one-to-one-by-group-response.md)(`JOINED_GROUP` 항목을 바꿈).
