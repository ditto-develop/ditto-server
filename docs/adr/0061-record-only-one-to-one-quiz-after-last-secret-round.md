# ADR 0061 — 마지막 시크릿 라운드 뒤에도 1:1 퀴즈를 받아 기록에만 남긴다

- 상태: Accepted (2026-12-06)
- 근거: 기획 요청 [1129] 미매칭자 퀴즈 다시 풀어보기 오류

## Context

[ADR 0053](0053-late-one-to-one-submission-for-secret-matching.md)은 마감 뒤 1:1 응시를 토 20:00(2차 라운드)까지만 받고, 그 뒤 일요일까지는 제출·조회를 4007 로 거절했다. 홈 ENDED 카드(SM-04)의 [지난 퀴즈 풀어보기]는 기록 탭으로만 보냈다.

토 20:00 뒤에 가입했거나 그 주 1:1 을 안 푼 사람은 기록 탭에 아무것도 없어 버튼이 막다른 길이었다. 기획은 이번 주 1:1 퀴즈를 풀게 하고, 다 풀면 퀴즈 기록에 남기기를 원한다. 이미 푼 사람에게는 버튼을 없앤다.

## Decision

- 토 20:00 부터 그 주 일요일까지(`QuizSubmissionWindow.RECORD_ONLY`) 이번 주 활성 1:1 셋의 제출·조회를 받는다. 플래그·셋 조건, 제재·한 주 한 유형(그룹 완주자 예외) 검사는 늦은 응시와 같다.
- 이 구간에 완주해도 남은 라운드가 없어 매칭되지 않는다. 늦은 완주(`isCompletedLate`)라 정규 매칭 풀과 마감 통계에도 들지 않고, 퀴즈 기록은 늦은 완주자 결과(마감 스냅샷 기준 비율)로 보인다.
- 4007(`QUIZ_SECRET_MATCHING_CLOSED`)은 더 내지 않아 지운다.
- 시크릿 매칭 홈 상태에 `canTakeQuiz`를 더한다. ELIGIBLE, 그리고 1:1 을 안 푼 채 맞은 ENDED 에서 참이다. FE 는 ENDED 이고 참일 때만 퀴즈 버튼을 띄운다. 상태 값은 늘리지 않는다 — 모르는 상태를 받은 옛 앱이 카드를 잃지 않게 한다.

## Consequences

- 얻음: 그 주 퀴즈를 놓친 사람도 일요일까지 풀고 기록에서 다른 사람 선택 비율을 볼 수 있다.
- 감수한 것: 토 20:00 직전에 풀기 시작해 뒤에 완주하면 라운드에 못 들고 기록에만 남는다. FE 완료 화면은 완주 뒤 홈 상태를 다시 물어 ENDED 면 "기록에 저장됐어요"로 안내한다.
- 감수한 것: 어드민 참여 현황에서 일요일 완주자도 늦은 완주자로 센다.

## Links

- 핵심 파일: `api/.../quiz/service/QuizSubmissionWindow.kt`, `api/.../match/SecretMatchingCard.kt`, `api/.../match/dto/SecretMatchingStateResponse.kt`.
- 관련 ADR: [0053](0053-late-one-to-one-submission-for-secret-matching.md)(늦은 응시), [0059](0059-secret-round-after-chat-room-ended.md).
