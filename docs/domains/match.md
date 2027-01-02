# match 도메인

> ⚠️ 이 도메인 코드를 수정하며 새 불변식·상태전이를 확인했으면 떠나기 전에 아래를 채워라.

매칭(1:1 / 그룹).

## 용어
`MatchCandidate`(1:1 후보), `PersonalMatch`(1:1 성사), `GroupMatch`(후보 그룹이자 성사 단위), `GroupMatchMember`(그룹 구성원), `InvitationStatus`(초대 응답 상태).

## 불변식
- **후보를 담는 곳이 타입마다 다르다.** 1:1은 `match_candidate`(페어 2행), 그룹은 `group_match` + `group_match_member`. 배치 대상 anti-join(`findEndedQuizSetsWithoutCandidates`)도 양쪽을 다 봐야 한다 — 한쪽만 보면 그 타입 퀴즈셋이 매주 재계산된다.
- 1:1 후보 풀 자격(점수화 전 하드 필터, `isValidPair`): 성별 상호 선호(`QuizProgress.preferredGender`, 기본 `OPPOSITE`)와 나이차 ≤10 — 둘 다 대칭 조건이라 점수화 **전**에 걸러 살아남는 페어가 항상 대칭이게 한다.
- **정규 매칭 풀은 응답 마감까지 완주한 사람이다**(`QuizProgress.isCompletedOnTime(endDate)`, #377). 마감 뒤에 완주한 사람은 시크릿 매칭 라운드가 맡는다. 배치·NO_MATCH 대상·어드민 재계산이 같은 풀(`MatchmakingService.findRegularPool`)을 쓴다.
- **성별·나이 미상 회원은 풀에서 빼지 않는다.** `MatchParticipant.gender·age`가 nullable 이고, 그 조건을 쓰는 1:1만 자격 미달로 거른다. 그룹은 두 조건을 쓰지 않으므로 미상 회원도 그대로 후보가 된다.
- 점수: 퀴즈 답변 일치율(`MatchScoreCalculator`).
- 1:1 선발: 회원마다 자격 페어를 점수 높은 순으로 5개 고르고, 둘 중 한 명이라도 고른 페어는 남긴다(`TopPicksSelector`, [ADR 0040](../adr/0040-one-to-one-top-picks-per-member.md)). 점수로 따로 거르지 않는다. 자격 상대가 있으면 누구나 후보를 받고(자격 상대가 5명 이상이면 최소 5명), 여러 사람이 고른 회원은 5명을 넘게 받는다.
- 동점 처리: 선발기가 매칭을 회원별 상위 5개 목록에 넣을 때마다 무작위 값을 하나씩 뽑고, 점수가 같으면 그 값으로 자른다. 점수가 다르면 결정적이고 동점만 무작위다(특정 회원이 늘 유리해지는 것 방지). 값을 두 회원이 같이 쓰면 같은 매칭을 함께 고르게 돼 남는 매칭이 줄어서 회원마다 따로 뽑는다. comparator 안에서 random 을 부르면 비교할 때마다 값이 달라져 정렬이 어긋나므로, 값은 넣을 때 한 번만 뽑아 둔다.
- **매칭은 페어를 객체로 모아 두지 않는다**([ADR 0044](../adr/0044-matching-pair-memory.md)). 페어 수가 인원의 제곱이라 객체로 모으면 수천 명에서 힙이 모자란다. 1:1은 페어를 하나씩 흘려보내며 회원마다 상위 5개만 들고 간다. 그룹은 모든 페어 점수가 필요해서 개수는 못 줄이고, 박싱 없이 `DoubleArray` 하나에 한쪽 방향만 담는다.
- 1:1 유니크: `PersonalMatch`는 `memberId1`=min/`memberId2`=max로 정규화 + `requesterId` 별도 보존. UK(`member_id_1`, `member_id_2`, `quiz_set_id`)로 방향 무관 중복 금지. 방향은 `receiverId()`/`counterpartOf()` 헬퍼로 복원.
- **1:1은 한 사람이 퀴즈셋당 끝나지 않은 성사 방 하나만 가진다**(#235, #405). 신청·수락 모두 둘 중 누가 이번 퀴즈셋에서 끝나지 않은 성사 방이 있으면 막는다. 내 쪽이 막히면 `ALREADY_MATCHED`(5003), 상대 쪽이 막히면 `COUNTERPART_ALREADY_MATCHED`(5010). 막힌 이유(두 사람의 성사 상태·후보 출처)는 `1:1 성사 검사 거절:` 로그에 남는다. 성사 방이 끝난 사람은 방이 끝난 뒤 시작한 시크릿 라운드의 후보하고만 다시 성사된다(아래 시크릿 매칭, [ADR 0059](../adr/0059-secret-round-after-chat-room-ended.md)). 그래서 한 셋에 한 사람의 `ACCEPTED`가 여럿일 수 있고, 성사 상태는 `OneToOneMatchStateReader`로 읽는다. 신청이 만들어지지 않으므로 신청 알림도 없다. 성사되면 두 사람이 그 퀴즈셋에서 주고받은 남은 `PENDING`은 `CANCELLED`가 된다(그룹 자동 거절과 같은 이유, 알림 없음). 같은 사람이 낀 신청·수락은 두 회원의 `member` 행을 id 순서로 잠근 뒤 판단해 줄을 세운다. 잠금이 트랜잭션의 첫 조회여야 해서, 수락은 `PersonalMatchFacade`가 두 회원 id를 먼저 읽고 `acceptMatch`가 그 id로 잠금부터 시작한다([ADR 0035](../adr/0035-personal-match-member-row-lock.md)). 매칭 행은 회원 잠금 뒤에만 쓴다. 순서가 바뀌면 정리 UPDATE와 엇갈려 교착이 된다.
- **1:1 신청은 그 퀴즈셋의 후보 쌍에만 된다**(#373). `match_candidate`에 두 사람 쌍이 어느 방향이든 있어야 하고, 없으면 `NOT_MATCH_CANDIDATE`(5011)다. 성사 전 열람 권한과 같은 판단(`existsPairByQuizSetId`)이다. 앱이 후보 화면에서만 신청하게 해도 서버가 따로 막는다. 검사는 성사 검사 뒤에 둔다. 정상 흐름에서는 나지 않고, 후보를 다시 만든 뒤 열어 둔 후보 화면에서 신청할 때 난다.
- `match_candidate`: 페어당 양방향 2행(`ownerMemberId`/`otherMemberId`)으로 저장(내 후보 조회 단순화). 정규 재계산은 `deleteByQuizSetId` 후 대체, anti-join 단일 쿼리 멱등 스케줄러(기본 매주 목 00:01, `test` 프로필 비활성). 행마다 만든 매칭(`candidate_origin`: REGULAR·SECRET_FIRST·SECRET_SECOND)을 남긴다.
- **시크릿 매칭 라운드**(IMP-2). 배경과 감수한 점은 [ADR 0054](../adr/0054-secret-matching-round.md). 끄는 스위치는 없다(#415). QA 에서 정규만 보려면 [매칭 기록 초기화] 뒤 [시크릿 매칭 지금 돌리기]를 누르지 않는다. 실제 금·토 20:01 크론은 실제 주의 활성 셋에만 돈다.
  - 1차·2차 라운드가 같은 1:1 퀴즈셋에 후보를 더한다(지우지 않는다). 라운드 시각은 `SecretMatchingSchedule` 한 곳이다.
  - 풀: 그 셋 완주자 중 완주 시각이 라운드 시각 전이고(`isCompletedBefore`, 시각 없음은 포함) 1:1 성사가 없거나 성사 방이 라운드 시각 전에 모두 끝난(`endedAt < roundStartsAt`) 활성 회원.
  - 다시 짝짓지 않는 쌍: 그 셋의 후보 쌍 ∪ 그 셋의 거절(REJECTED) 쌍. 대기·자동 취소 신청 쌍은 다시 짝지을 수 있다. 선발은 정규와 같은 상위 5명 규칙.
  - 셋 하나에 라운드 하나가 자기 트랜잭션이고, 셋 행 잠금(`QuizSetRepository.findWithLockById`)을 먼저 잡는다. 같은 라운드 후보가 있으면 건너뛴다.
  - 배치(`MatchingBatchFacade.runSecretRound`)는 시각이 지난 가장 늦은 라운드 하나만 돌린다. 정규 배치를 먼저 부르고, 정규가 이번에도 실패한 셋은 건너뛴다.
  - 정규 매칭 결과 알림은 정규 후보를 받은 회원에게만 간다(`findRegularOwnerMemberIdsByQuizSetId`).
  - 1:1 후보 응답(`GET /api/v1/matches/1on1`)은 정규·시크릿 후보를 한 목록에 점수순으로 주고 `candidateOrigin`을 붙인다. 그룹 구성원 카드에는 이 필드가 없다.
  - 성사 방이 끝난 사람은 후보 응답에서 다시 성사될 수 없는 후보(정규 후보, 방이 끝나기 전 라운드의 후보)가 빠진다. 후보 쪽 방이 끝났을 때도 같은 기준으로 뺀다. 다른 사람과 대화방에 있는 후보도 뺀다(#444). 신청하면 5010 으로 거절되는데 신청 이력이 없으면 앱이 미리 알 수 없어서다. 내 성사 상대는 남긴다(성사 화면이 이 목록에서 상대를 찾는다). 목록을 받은 뒤 성사되는 경합은 신청·수락의 5010 이 막는다. 규칙은 `VisibleMatchCandidateReader` 한 곳이고 홈 카드도 같이 쓴다. 뺀 후보는 `1:1 후보 목록에서 뺌:` 로그에 남는다. 어드민·QA 콘솔은 후보 행을 그대로 보여 줘서 앱 목록보다 많을 수 있다. 매칭 현황의 `hasAcceptedMatch`·`acceptedMatchUserId`는 끝나지 않은 방의 성사만 본다.
- **시크릿 매칭 홈 상태**(`GET /api/v1/matching/secret-state`)는 서버 시각으로 카드 하나를 정한다. 판단은 `SecretMatchingCard.determine` 한 곳이고, 아래 순서대로 먼저 맞는 것이 카드다.
  - 이번 주 활성 1:1 셋 없음·응답 마감 전·1:1 성사 방에 있음·성사 그룹 방에 있음·경고 제재 중이면 `NONE`.
  - 시크릿 후보가 있으면 일요일까지 `SECRET_RESULT`. 토 라운드에 새 후보가 없어도 금 후보로 그렇다. 성사 방이 끝난 사람은 방이 끝난 뒤 라운드의 후보만 센다.
  - 성사 방이 끝난 사람은 방이 토 20:00 정각이나 그 뒤에 끝났으면 `NONE`이다. 그 전에 끝났으면 지금이 토 20:00 전일 때 `AUTO_ENTERED`, 지나면 `ENDED`다. 시크릿 후보는 목록에 보이는 것만 센다. 후보가 모두 다른 사람과 성사됐으면 `SECRET_RESULT`가 아니라 아래 순서로 내려간다(#444).
  - 1:1 완주자는 늦게 완주했으면 자기 라운드 전까지 `WAITING`, 그다음 토 20:00 전이면 `AUTO_ENTERED`, 그 뒤는 `ENDED`(목요일 후보가 남아 있어도).
  - 1:1 미완주자는 토 20:00 전이면 `ELIGIBLE`, 그 뒤는 `ENDED`. 둘 다 `canTakeQuiz=true`라 FE 가 퀴즈 버튼을 띄운다(ENDED 뒤 답은 기록에만 남는다, ADR 0061). 완주자의 `ENDED`는 `canTakeQuiz=false`. 그룹 완주자는 그룹 응답을 기다리는 동안 `NONE`이다. 언제부터 1:1 을 풀 수 있는지는 퀴즈 제출 검사와 같은 `GroupMatchingStatus.canTakeOneToOne`으로 정한다(`docs/domains/quiz.md`의 한 주 한 유형 예외). 매칭 현황 API 의 그룹 플래그(`groupDeclined`·`groupJoined`·`groupJoinPending`)도 같은 상태에서 만든다.
  - `nextRoundAt`은 늦은 완주자는 자기 라운드, 그 밖에는 지금 뒤의 첫 라운드다.
  - 방 종료·나가기 시각은 서버 시각으로 찍혀서 QA 에서 시각을 옮긴 뒤 방을 끝내면 그 시각이 라운드와 비교된다. QA 콘솔 방 화면에 종료 시각이 보인다. 오버라이드 시각은 흐르지 않아서 옮긴 시각이 그대로 종료 시각이 되고(예: [시크릿 1차 직후]면 금 20:01, 1차 뒤 종료), 시각을 되돌려도 이미 끝낸 방의 종료 시각은 그대로다. 시나리오마다 [매칭 기록 초기화] → [정기 매칭 지금 돌리기] → 신청·수락으로 새 성사부터 시작한다. 라운드마다 성사됐던 회원이 다시 들어갔는지·빠졌는지는 `시크릿 라운드 성사 회원:` 로그에 남는다.
  - 라운드 cron 은 실제 시각에만 돈다. 시각 오버라이드로 라운드 뒤로 옮겼으면 어드민 [시크릿 매칭 지금 돌리기]를 눌러야 후보가 생긴다. 실제 운영에서도 배치가 도는 동안(라운드 정각 뒤 1~2분, 정규 배치 전인 목 00:00~00:01)은 한 단계 앞서거나 늦은 카드가 잠깐 내려갈 수 있다.
  - 판단에 쓴 사실은 `시크릿 매칭 홈 카드:` 로그 한 줄에 남는다(`matchState=RoomEnded(endedAt=...)` 등). 경고 제재는 확정한 다음 주 월요일부터라 QA 는 지난주 시각에서 걸어야 이번 주에 보인다.
- **시크릿 매칭 후보가 생긴 1:1 셋은 정규 재생성을 거부한다**(`MATCH_CANDIDATES_SECRET_ROUND_STARTED`, 5012). QA 도구의 [매칭 기록 초기화]는 시크릿 후보와 그 셋을 가리키는 매칭 알림(결과·노매칭·시크릿 결과·시크릿 안내)까지 지운다. 퀴즈 열림·마감 알림은 남긴다.
- 그룹 유니크: `GroupMatchMember`(UK `room_id`+`member_id`). `GroupMatch`의 `quizSetId` UK 없음 → 퀴즈셋당 다수 그룹, 구조상 한 멤버가 같은 퀴즈셋의 여러 후보 그룹에 속할 수 있지만, 배치는 겹치지 않게 나눠 한 그룹에만 넣는다(ADR 0033).
- **매칭이 다루는 퀴즈셋은 이번 운영 주 것뿐이다**(`MatchWeekPolicy`, [ADR 0026](../adr/0026-matching-scoped-to-operation-week.md)). 기준은 "조회자가 **이번 운영 주에** 완주한 해당 타입 퀴즈셋"(`findCompletedQuizSetInWeek`)이며, 주차 무관 조회는 레포에 없다. 후보 행은 지난 주 것도 남으므로 주차로 좁히지 않으면 지난 사이클 후보가 계속 노출된다 — 1:1·그룹이 타입별로 독립해 최신 셋을 찾기 때문에 한쪽만 이번 주인 응답이 섞인다. 후보 응답은 `weekStartedOn` + `year`/`month`/`week`를 함께 내려준다(ADR 0010 규약).
- **응답 경로도 이번 주만 받는다.** 그룹 수락·거절, 1:1 요청·수락·거절은 대상 퀴즈셋이 이번 주가 아니면 `NOT_MATCHING_PERIOD`(5008) — 화면에서 감추는 것만으로는 지난 주 그룹이 오늘 성사돼 채팅방이 열리는 것을 못 막는다. 그룹은 여기에 더해 **그 주 금요일 00:00(채팅 개방) 이후 응답을 받지 않는다**(`GroupResponseDeadline`, [ADR 0036](../adr/0036-group-response-deadline-friday.md)). 1:1은 주차만 본다.
- 후보 관계는 **성사 전 열람 권한**의 근거이기도 하다: `MatchAccessChecker.isMatchCandidate`가 위와 같은 기준 퀴즈셋의 후보로 판정한다. 1:1은 `match_candidate` 페어 행(방향 무관, `existsPairByQuizSetId`), 그룹은 같은 후보 그룹에 양쪽이 거절하지 않고 남아 있는지(`existsSharedCandidateGroup`). 이 판정을 쓰는 경로가 같아야 한다 — 어긋나면 후보 카드는 보이는데 소개노트는 403이 된다. 실제로 프로필·평점이 이 판정에서 빠져 있어 후보 평점 조회가 전부 403이었고, [ADR 0029](../adr/0029-peer-profile-candidate-summary-tier.md)에서 같은 모델로 합쳤다. 공개 범위는 `docs/domains/intronote.md`·`docs/domains/review.md` 참고.

- 근거 ADR: `docs/adr/0007-matching-pure-pipeline.md`(순수 파이프라인·대칭 필터·동점 무작위), `docs/adr/0008-matching-entity-uniqueness-modeling.md`(페어 정규화·참여/거절 분리), `docs/adr/0025-intro-note-candidate-preview.md`(후보 기반 성사 전 열람), `docs/adr/0026-matching-scoped-to-operation-week.md`(이번 운영 주로 고정).

### 그룹 매칭

- **겹치지 않는 분할**([ADR 0033](../adr/0033-group-matching-disjoint-partition.md), #227): 참여자를 서로 겹치지 않는 그룹으로 나눈다(`GroupMatchingProcessor`) — **한 사람은 최대 한 그룹 후보만 받는다.** 화면이 그룹 후보를 하나만 보여주고, 겹친 그룹은 한쪽 성사(자동 거절)로 무너지기 때문이다. 우선순위는 ① 매칭 못 받는 사람 최소화 → ② 그룹 점수. 그룹 수는 `⌈N / 6⌉`에서 시작해 인원을 균등 분배하고(7명 → 4+3), 차단 때문에 전원을 못 담으면 그룹 수를 늘린다(6명 + 차단 → 3+3). 배정은 차단 많은 사람부터 탐욕으로 하고 그룹 간 교환으로 점수를 올린다. 그래도 못 담는 사람만 빠진다(4명 + 차단 → 3명 하나). 그룹에는 1:1의 회원별 상위 5명 선발이 없다.
- **그룹 인원**(`GroupSizePolicy`): 최소 3명, 최대 6명(#287). 그룹 수를 `⌈N / 6⌉`개로 잡고 균등 분배한다. 12명 → 6+6, 13명 → 5+4+4, 31명 → 6+5+5+5+5+5.
- **성별·나이 하드 필터가 없다.** 기획에 없고, 성별이 둘뿐이라 3명 이상이 서로 전부 이성인 조합은 존재할 수 없다. 차단만 반영해 차단 관계인 두 사람을 같은 그룹에 넣지 않는다.
- **점수가 두 종류다.** 선발용은 구성원 **모든 페어** 점수의 평균(`group_match.score`, 저장). 화면 표시용은 **나와 각 구성원**의 일치 문항 수 평균으로 다른 값이라 조회 시점에 계산한다(`GroupCandidateService`).
- **상태 전이**: 배치가 `group_match`(비활성·score) + `group_match_member`(`PENDING`)로 깔고, 각자 수락·거절한다. 마감까지 응답하지 않으면 참여로 본다(아래 자동 참여). 수락자가 3명에 닿으면 성사(`isActive`)되고 금요일에 채팅방이 열린다. 채팅방에는 **수락한 사람만** 들어간다. 수락·거절 모두 되돌릴 수 없다.
- **성사되지 못한 그룹은 상태를 바꾸지 않고 알림만 낸다**(`UnformedGroupNotifier`). 마감(그 주 금요일 00:00 — 채팅 개방과 같은 순간)까지 3명에 못 닿으면 수락자에게 `GROUP_NOT_FORMED`를 보낸다. 취소 플래그를 따로 두지 않는 이유: `is_active=false`가 이미 "성사되지 않음"이고, 재발송은 알림 유형의 `ONCE_PER_TARGET`(대상 = `group_match.id`)이 막아 상태 없이도 멱등이다. 다만 그 멱등은 알림 행이 살아 있는 동안만이라(30일 뒤 purge) 스캔을 마감이 가장 최근에 지난 주와 그 앞 2주로 자른다. 알림이 없던 동안 수락자는 채팅방이 왜 안 열리는지 알 수 없었다(QA BUG-071).
- **자동 거절 (다른 그룹 수락)**: 한 그룹을 수락하면 같은 퀴즈셋의 남은 `PENDING` 초대가 모두 `DECLINED`가 된다. 한 주에 열리는 채팅방이 하나뿐이라서다. 거절당한 그룹의 다른 구성원에게는 알리지 않는다.
- **자동 참여 (미응답)**: 마감(그 주 금요일 00:00)까지 응답하지 않은 초대를 스케줄러가 참여로 바꾼다(`UnansweredGroupInvitationJoiner`, [ADR 0056](../adr/0056-group-invitation-default-join.md)). 화면 기본값이 "참여하기"이고 CTA 가 "거절하기"뿐이라서다.
  - 초대 상태뿐 아니라 수락자 수·성사·채팅방까지 수락할 때와 똑같이 바꾸고, 그룹마다 트랜잭션을 따로 쓴다.
  - 활동 중이 아닌 회원(탈퇴·정지·차단)의 초대와 이미 끝난 방의 초대는 거절로 바꾸고 그룹마다 로그를 남긴다. 정지가 끝났는데 상태가 아직 돌아오지 않은 회원은 활동 중으로 본다.
  - 자동 참여로 성사된 그룹에는 `GROUP_FORMED` 대신 채팅방 오픈 알림만 간다.
  - 미응답 초대가 남은 그룹에는 인원 미달 안내를 보내지 않는다. 자동 참여가 처리한 뒤에 보낸다.
  - 마감이 가장 최근에 지난 주만 보고, 그 주 채팅이 끝나는 월 00:00 뒤에는 하지 않는다. 그때까지 못 바꾼 초대는 대기로 남는다.
- **수락 경로는 방 행을 비관적 잠금**한다([ADR 0011](../adr/0011-rematch-pessimistic-lock.md)). 잠금이 없으면 동시 수락이 각자 낡은 수락자 수를 보고 둘 다 채팅방을 만들려다 `chat_room (source_type, source_id)` 유일키에 걸려 한쪽 트랜잭션이 통째로 롤백된다. 잠금 조회가 트랜잭션 **첫 접근**이어야 한다(규칙 5).
- **후보 재생성은 응답이 시작되면 거부한다**(`GroupCandidateWriter` → `MATCH_CANDIDATES_ALREADY_RESPONDED`, 기존 후보는 그대로). `group_match` 하나가 후보이자 성사 상태라, 지우면 열린 채팅방이 가리킬 곳을 잃는다. 조용히 건너뛰지 않고 예외로 알리는 이유: 어드민이 재생성을 눌렀는데 성공처럼 보이면 안 된다.
- **후보 생성은 퀴즈셋마다 자기 트랜잭션**이다 — `generateMatchingCandidates`(`@Transactional`)를 배치(`MatchingBatchFacade.runScheduledMatching`)가 **트랜잭션 없이** 프록시로 부른다. facade 나 그 호출자에 `@Transactional`을 붙이면 격리가 깨진다. 배치는 셋을 돌며 실패는 경고 로그만 남기고 계속한다([ADR 0027](../adr/0027-matching-batch-per-quiz-set-transaction.md)). 후보가 없는 셋만 고르지만(anti-join) 대상 선정 직후 어드민 재생성·수락이 끼어들면 위 예외를 만날 수 있고, 그때 다른 셋의 후보까지 롤백되면 안 된다. 실패한 셋은 다음 배치가 다시 집고(마감 2주 안, `MatchingBatchFacade.RETRY_WINDOW_DAYS` — 후보 0건으로 끝난 셋이 영원히 재계산되지 않게), 반환하는 ID(알림 대상)는 성공한 셋만이다.
- **재생성 결과는 저장하지 않는다.** `generateMatchingCandidates`가 `CandidateGenerationSummary`(후보 풀 인원·삭제/저장 행 수·매칭 목록)를 돌려주고, 어드민 화면은 flash로 한 번 보여주며 REST(`/api/v1/admin/quiz-sets/{id}/matching/regenerate`)는 `data`에 실어 준다. 서버 로그(info)에도 같은 내용을 남긴다.
- **어드민 참여 현황(`/admin/quiz-sets/{id}/participants`)의 "후보가 없는 이유"는 지금 DB 상태로 다시 계산한 값이다.** 매칭 이력을 따로 저장하지 않기 때문이다. 배치와 같은 풀(`MatchmakingService.loadMatchingPoolParticipants`)과 자격 판단(`OneToOneMatchingProcessor.findMemberIdsWithEligiblePair`)을 쓰고, 단계 순서는 `OneToOneMissFinder` 한 곳에서 정한다.
  - 진행 기록의 수정 시각(`updatedAt`)이 저장된 후보보다 늦으면 "매칭 뒤 퀴즈 완료"로 따로 표시하고, 다시 계산하는 풀에서도 뺀다. 그 사람들이 섞이면 매칭 때 없던 짝이 생겨서 원래 참여자의 이유가 달라진다(매칭 뒤에 만든 더미가 흔한 경우).
  - 응답 마감 뒤에 완주한 회원은 "응답 마감 뒤 퀴즈 완료"로 따로 표시하고 다시 만들기를 권하지 않는다. 다시 만들어도 정규 풀에 들지 않는다. 판정 순서는 `PrePoolMiss` 한 곳이다.
  - 시크릿 매칭 후보에는 "시크릿 매칭 1차/2차" 배지를 붙인다.
  - 매칭 시각(첫 후보 생성 시각)은 정규 후보로만 정한다. 시크릿 후보만 있으면 정규 매칭 전으로 본다.
  - 자격 상대가 있으면 매칭이 반드시 후보를 주므로 선발을 다시 돌리지 않는다. 자격 상대가 있는데 저장된 후보가 없을 때, 아직 매칭을 돌리지 않았으면 "매칭 전", 돌렸으면 "지금 다시 매칭하면 후보가 됨"으로 표시한다.
  - 규칙을 바꾸기 전(ADR 0040 이전)에 만든 후보가 남은 셋에서는 컷으로 빠졌던 회원도 "지금 다시 매칭하면 후보가 됨"으로 보인다. 상태가 아니라 규칙이 바뀐 것이라, 실회원 셋은 안내대로 재생성하지 않는다.
  - 제외 정책에 걸린 이유는 회원 상태와 이 퀴즈셋의 성사 기록으로 확인한다. 생성 뒤에 성사·정지된 변화는 지금 상태로 반영된다.
- `group_match_decline` 테이블은 남아 있으나 코드가 쓰지 않는다 — 거절은 `InvitationStatus.DECLINED`로 그룹별로 남는다.

## 상태 전이
- 1:1 `match/entity/PersonalMatchStatus`: `PENDING` → `ACCEPTED`(수신자 수락) / `REJECTED`(수신자 거절) / `CANCELLED`(두 사람 중 한쪽이 다른 신청으로 성사됨). 모두 되돌릴 수 없다. `EXPIRED`는 정의만 있고 쓰는 경로가 없다.
- 상태 enum: `match/entity/InvitationStatus`(그룹 초대: `PENDING` → `ACCEPTED`/`DECLINED`, 되돌릴 수 없음).

## 핵심 파일
- 엔티티: `domain/src/main/kotlin/com/ditto/domain/match/entity/`
- 리포지토리: `domain/src/main/kotlin/com/ditto/domain/match/repository/` (+ `querydsl/`)
