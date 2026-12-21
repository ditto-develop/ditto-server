# ADR 0065 — 비회원 웹 퀴즈는 목요일 마감 스냅샷을 그대로 공개한다

- 상태: Accepted (2026-12-21)
- 근거: [IMP-3 요청서](https://github.com/ditto-develop/ditto-server/wiki/IMP-3-Public-Web-Quiz), 이슈 #425

## Context

로그인하지 않은 웹 방문자에게 지난 회차 1:1 퀴즈 문항과 선택지별 응답 비율을 월요일 00:00 KST부터 보여 준다. FE 요청서는 다음을 제안했다.

- 공개용 집계를 따로 만들고 팀원·테스트 계정, `completed_at` 이 없는 과거 행을 뺀다.
- 월요일 00:00 배치로 공개 버전을 굳힌다. 휴회·빈 집계·12문항 불일치면 게시하지 않는다.
- 일시 오류는 HTTP 503, 미게시는 `data: null`, 서버 시각은 CORS 로 `Date` 헤더를 열어 읽는다.
- 공개용 서버 플래그 `PUBLIC_WEB_QUIZ` 를 둔다.

운영 데이터(11/16~12/14 1:1 셋)를 보면 주당 완주자 51~83명 중 어드민은 0~2명이고, `completed_at` 이 null 인 행은 11/16 주부터 없다. 더미는 운영 QA 스위치가 꺼져 있어 생기지 않는다. `USER` 역할로 참여한 팀원은 가려낼 방법이 없다.

## Decision

- 비율은 목요일 마감 스냅샷(`quiz_choice_stat.select_count / quiz_set_stat.participant_count`)을 그대로 쓴다. 소수 넷째 자리까지 반올림하고 문항 안 합을 1로 맞추지 않는다. 별도 집계·테이블·마이그레이션은 없다.
- 공개 대상은 조회 시점 서버 시각(오버라이드 포함) 기준 지난 운영 주의 활성 1:1 셋이다. 월요일 00:00 에 지난주가 바뀌므로 배치를 두지 않는다. 스냅샷이 없으면 기존 지연 생성이 만든다.
- 셋이 없거나 마감까지 완주한 사람이 0명이면 미게시다. 문항 수(12개)는 검사하지 않는다.
- 응답 규칙은 다른 API와 같다. 오류도 HTTP 200 + `success=false` 다.
- 서버 시각은 응답 본문 `serverTime` 으로 준다. 그래서 미게시는 `data: null` 이 아니라 `quizSet: null` 이다.
- 경로는 API Key 만 받는 체인(`apiKeyOnlySecurityFilterChain`)에 둔다. 응답은 `Cache-Control: no-store`.
- 서버 플래그는 두지 않는다(FE 와 합의).

## Consequences

- 웹 숫자와 앱 기록 탭 숫자가 같다. 어드민 0~2명이 섞여 비율이 1~2%p 움직일 수 있다(#367 에서 어드민도 실제 참여자로 보기로 했다).
- 월요일 배치가 없어 실패·재시도·중복 공개를 따로 다룰 일이 없다. 대신 요청마다 DB 를 3~4번 읽고 캐시가 없다. 부하가 문제가 되면 서버 캐시를 붙인다.
- 목요일 배치가 놓친 셋이면 이 공개 경로가 스냅샷을 처음 만든다(쓰기). 동시 요청은 머리 행 유니크가 막아 한 번만 만들어진다.
- 문항 문구는 최신 값이다. 공개 뒤 어드민이 문구를 고치면 웹에도 바로 보인다.
- 비율에서 참여 인원을 대략 역산할 수 있다. 앱 홈에도 나오는 값이라 감수한다.
- `serverTime` 은 오버라이드 시각이라 dev 에서 월요일 경계를 QA 할 수 있다. `Date` 헤더는 실제 시계라 그게 안 된다.
- 요청 수 제한은 없다. API Key 가 웹 번들에 있어 사실상 공개라, 남용이 보이면 출시 알림 신청처럼 IP 한도를 건다.

## Links

- 핵심 파일: `api/.../quiz/service/WebQuizService.kt`, `api/.../quiz/controller/WebQuizController.kt`, `QuizStatSnapshot.ratioOf`.
- 관련: [ADR 0045](0045-launch-notification-public-endpoint.md)(비회원 공개 엔드포인트), `docs/domains/quiz.md` 퀴즈 기록·통계.
