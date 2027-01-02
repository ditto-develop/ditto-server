# ADR (Architecture Decision Records)

되돌리기 어렵거나 대안이 있었던 결정을, 나중에 "왜 이렇게 했지?"를 답할 수 있게 한 건 = 한 파일로 남긴 기록.

## 목록

- [0001 — AI 에이전트 문서 계층 도입](0001-agent-doc-hierarchy.md)
- [0002 — 다중 SecurityFilterChain로 인증 계층 구성 (미매칭 경로는 deny-all)](0002-security-filter-chain-deny-all-default.md)
- [0003 — JWT subject를 내부 memberId로 고정 (소셜 식별자 결합 제거)](0003-jwt-subject-member-id.md)
- [0004 — OAuth 콜백을 302 FE 리다이렉트로, refreshToken은 HttpOnly 쿠키로](0004-oauth-callback-redirect-and-cookie.md)
- [0005 — 카카오 동의항목을 콜백 쿼리가 아닌 GET /api/v1/users/me로 전달](0005-kakao-consent-via-me-api.md)
- [0006 — 어드민 인가를 @PreAuthorize가 아닌 JwtAuthenticationFilter 경로 검사로](0006-admin-authz-filter-path-check.md)
- [0007 — 1:1 매칭을 순수 컴포넌트 파이프라인으로 분해 (대칭 하드필터 + 동점 무작위)](0007-matching-pure-pipeline.md)
- [0008 — 매칭 엔티티 유니크 모델링: 1:1 페어 정규화 + 그룹 참여/거절 테이블 분리](0008-matching-entity-uniqueness-modeling.md)
- [0009 — WebSocket(STOMP) 인증: 핸드셰이크 개방 + 프레임 레벨 인증·구독 인가](0009-websocket-stomp-auth.md)
- [0010 — 주간 식별자 SSOT를 weekStartedOn(그 주 월요일 날짜)으로 정규화](0010-week-identifier-week-started-on.md)
- [0011 — 평가 데이터 모델: 진행 단위/응답 분리와 상태 표현 최소화](0011-review-progress-and-answer-split.md)
- [0014 — ECS 태스크 메모리 예산 재배분: Metaspace 128m→256m, 힙 비율 45%→35%](0014-ecs-metaspace-heap-rebalance.md) (힙 비율 → 0063)
- [0015 — chat_room의 원본 식별자는 (source_type, source_id)로 접두어를 맞춘다](0015-chat-room-source-type-naming.md)
- [0016 — 회원 탈퇴는 소프트 삭제로 처리하고 30일 안에 재가입하면 복구한다](0016-member-leave-soft-delete-and-restore.md)
- [0018 — 알림은 문구를 확정해 적재하고, 적재는 비즈니스 트랜잭션을 되돌리지 않는다](0018-notification-center-append-and-read.md)
- [0024 — 어드민 문항 편집은 폼 한 번으로 저장하고, 순서는 화면 순서로 매긴다](0024-admin-quiz-bulk-edit-implicit-order.md)
- [0025 — 성사 전 소개노트는 후보에게 3문항만 연다](0025-intro-note-candidate-preview.md)
- [0026 — 매칭이 다루는 퀴즈셋을 이번 운영 주로 고정](0026-matching-scoped-to-operation-week.md)
- [0027 — 매칭 배치는 퀴즈셋마다 별도 트랜잭션으로 돈다](0027-matching-batch-per-quiz-set-transaction.md)
- [0028 — 어드민 애플 로그인은 폼 POST 콜백 한 경로만 CSRF 예외](0028-admin-apple-login-csrf-exemption.md)
- [0029 — 타인 프로필·평점 열람을 성사 전 후보까지 열되, 후보에게는 요약만](0029-peer-profile-candidate-summary-tier.md)
- [0030 — 애플 도메인을 CORS 허용 origin에 넣는다](0030-apple-web-callback-cors-exemption.md)
- [0031 — 재매칭 의사를 상대에게 공개한다 (상호 선택 비공개 → 신청/수락)](0031-rematch-request-visible-to-counterpart.md)
- [0032 — 닉네임을 확인 시점에 10분 예약하고, 프로필 수정 변경을 2회/14일로 묶는다](0032-nickname-reservation-and-change-limit.md)
- [0033 — 그룹 매칭을 겹치지 않는 분할로 바꾼다](0033-group-matching-disjoint-partition.md)
- [0034 — refresh 토큰 회전에 30초 유예를 둔다](0034-refresh-token-rotation-grace.md) (→ 0060으로 대체)
- [0035 — 1:1 신청·수락을 회원 행 잠금으로 줄 세운다](0035-personal-match-member-row-lock.md)
- [0036 — 그룹 초대 응답 마감을 금요일 00:00으로 맞추고 미응답을 자동 거절한다](0036-group-response-deadline-friday.md)
- [0037 — 그룹 평가·재매칭 명단에 나간 사람을 포함한다](0037-group-review-roster-includes-leavers.md)
- [0038 — 어드민 QA 콘솔은 앱 API 컨트롤러를 더미 principal 로 그대로 호출한다](0038-admin-qa-console-acts-as-dummy.md)
- [0039 — 어드민 QA 도구는 환경변수 스위치 뒤에 둔다](0039-admin-qa-tools-env-switch.md)
- [0040 — 1:1 후보는 회원마다 상위 5명을 고르고 한쪽만 골라도 남긴다](0040-one-to-one-top-picks-per-member.md)
- [0041 — App Store 심사용 데모 로그인은 정해 둔 소셜 계정 하나로만 연다](0041-app-store-review-login.md)
- [0042 — 애플 서버 간 알림을 탈퇴로 반영하고, 앱 안 탈퇴 때 애플 토큰을 폐기한다](0042-apple-server-notifications-and-token-revoke.md)
- [0043 — 채팅 본문은 서버에서 암호화해 저장하고 종단간 암호화는 미룬다](0043-chat-content-server-side-encryption.md)
- [0044 — 매칭은 페어를 객체로 모아 두지 않는다](0044-matching-pair-memory.md)
- [0045 — 출시 알림 신청은 API Key 전용 체인에 두고, IP당 한도를 인메모리로 건다](0045-launch-notification-public-endpoint.md)
- [0046 — 어드민 운영 지표는 서버가 집계 결과만 넘기고 화면 JS 가 계산해 그린다](0046-admin-stats-render-in-browser.md)
- [0047 — 운영 지표에서 운영자가 챙겨 볼 회원 목록은 id·닉네임·건수만 내린다](0047-admin-stats-member-lists.md)
- [0048 — 가입 이탈 장의 회원 목록은 가입 진행 정보까지 내린다](0048-admin-stats-signup-dropout-lists.md)
- [0049 — 크론은 ShedLock(만료 시각 기록형 DB 락)으로 한 인스턴스에서만 돌린다](0049-scheduler-lock-shedlock.md)
- [0050 — 태스크 정의는 커밋 이미지를 가리키고, OOM 이 나면 JVM 을 바로 끝낸다](0050-ecs-image-pinning-and-oom-exit.md) (힙 상한 → 0063)
- [0051 — 서버 기능 플래그는 DB 한 행 + 인스턴스별 1분 캐시로 두고 어드민 화면에서 바꾼다](0051-server-feature-flags.md)
- [0052 — 1:1·재매칭 방에서는 상대의 문항별 답을 보여 준다 (ADR 0020 갱신)](0052-pair-room-answer-compare.md)
- [0053 — 시크릿 매칭을 위해 마감 뒤 1:1 응시를 토 20:00까지 받는다](0053-late-one-to-one-submission-for-secret-matching.md) (일부 → 0061)
- [0054 — 시크릿 매칭 라운드는 같은 퀴즈셋에 후보를 더하고, 실제 시각 cron 과 셋 잠금으로 돈다](0054-secret-matching-round.md)
- [0055 — 그룹 완주자의 1:1 응시 시점은 그 주 그룹 상태로 정한다](0055-group-finisher-one-to-one-by-group-response.md)
- [0056 — 그룹 초대에 응답하지 않으면 마감에 참여로 본다](0056-group-invitation-default-join.md)
- [0057 — 1:1 대화방은 수락하는 즉시 연다(목요일 포함)](0057-one-to-one-chat-opens-on-acceptance.md)
- [0058 — 재매칭 대화방은 월~수에 연다](0058-rematch-chat-opens-on-weekdays.md)
- [0059 — 성사 방이 끝난 사람은 그 뒤 시크릿 라운드에 다시 넣는다](0059-secret-round-after-chat-room-ended.md)
- [0060 — refresh 회전 전 토큰은 새 토큰이 처음 쓰일 때까지 받아 준다](0060-refresh-token-rotation-until-successor-used.md)
- [0061 — 마지막 시크릿 라운드 뒤에도 1:1 퀴즈를 받아 기록에만 남긴다](0061-record-only-one-to-one-quiz-after-last-secret-round.md)
- [0062 — 메트릭 수집 주기를 60초로 둬 Grafana Cloud 무료 한도 안에 둔다](0062-alloy-scrape-interval-60s-for-free-tier.md)
- [0063 — API 힙 상한을 태스크 메모리의 35%(약 358MB)로 둔다](0063-api-heap-max-ram-percentage-35.md)
- [0064 — 푸시에 소리·진동을 켠다 (iOS 기본 소리, Android 앱 채널)](0064-push-sound-and-vibration.md)
- [0065 — 비회원 웹 퀴즈는 목요일 마감 스냅샷을 그대로 공개한다](0065-public-web-quiz-reuses-closing-snapshot.md)
- [0066 — 시스템 공지에 눌렀을 때 갈 링크를 공지마다 둔다 (앱 경로 또는 https 주소)](0066-system-notice-deep-link.md)
- [0067 — refresh 쿠키를 앱 화면과 같은 호스트(ditto.pics)에서 심는다](0067-refresh-cookie-on-app-host.md)
- [0068 — 퀴즈 결과 댓글의 보는 사람별 표시와 답글 알림 묶기](0068-quiz-comment-visibility-and-reply-notification.md)
- [0069 — 어드민 회원 화면에서 평가 원문을 쓴 사람과 함께 보여 준다](0069-admin-member-review-originals.md)
- [0070 — 1:1 평가 문항은 평가를 열 때 정해 평가에 새기고, 답에도 버전을 남긴다](0070-chat-end-review-questions.md)

## 언제 ADR을 쓰는가

- 되돌리기 어려운 결정(스키마·인증 구조·외부 연동처럼 나중에 바꾸기 비싼 것).
- 대안이 있었고 그중 하나를 골랐을 때 — 고른 이유와 버린 이유가 나중에 궁금해질 것.
- 코드만 봐서는 "왜?"가 안 보이는 결정(비결정적 무작위, 경로 prefix 인가, 사후 기록한 굳은 결정 등).

반대로 코드·이름으로 자명하거나 쉽게 되돌릴 수 있는 선택은 ADR로 남기지 않는다.

## 쓰는 법

1. [`0000-template.md`](0000-template.md)를 복제한다.
2. 다음 빈 번호(현재 최댓값 + 1)로 `NNNN-영문-슬러그.md` 파일명을 짓는다.
3. 상태를 `Proposed`/`Accepted`로 두고 ## Context / ## Decision / ## Consequences / ## Links를 채운다.
4. 폐기되면 해당 ADR을 지우지 말고 상태를 `Superseded(→ NNNN)`로 바꿔 이력을 남긴다.
5. 이 목록에 한 줄 링크를 추가한다.
