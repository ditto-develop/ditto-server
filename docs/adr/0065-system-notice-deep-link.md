# ADR 0065 — 시스템 공지에 눌렀을 때 갈 링크를 공지마다 둔다 (앱 경로 또는 https 주소)

- 상태: Accepted (2026-12-21)
- 근거: 운영 요청("공지 푸시를 누르면 공지사항으로 가게"), 이슈 #426, ditto-fe#66

## Context

`SYSTEM_NOTICE`는 deepLink 가 없어 푸시나 알림 센터에서 눌러도 앱만 열렸다. 운영은 공지를 보낼 때 노션 공지사항 글로 바로 보내고 싶어 한다.
앱의 "공지사항"은 앱 화면이 아니라 노션 페이지(설정 화면이 `window.open`으로 연다)라, 앱 경로만 받는 지금 deepLink 로는 보낼 수 없다.
FE 는 deepLink 를 `toInternalPath`로 걸러 `/` 경로와 `ditto.pics` 주소만 받고 나머지는 무시한다.

## Decision

- `system_notice.deep_link`(nullable)에 공지마다 갈 곳을 남긴다. `SYSTEM_NOTICE`의 `DeepLinkTarget`을 `SYSTEM_NOTICE_LINK`(공지 행을 읽음)로 바꿔, 수신자별 알림이 `target_id`로 공지를 읽어 푸시와 알림 목록에 같은 값을 준다. 알림 행에 링크를 복사하지 않는다(다른 유형과 같이 대상 행에서 정한다).
- 받는 값은 `/`로 시작하는 앱 경로나 `https://` 주소다. 앱 경로는 끝 슬래시를 붙이고, `//host`·`/\host`처럼 브라우저가 다른 사이트로 읽는 경로는 거부한다. 외부 주소의 호스트는 제한하지 않되, 앱 웹뷰 안에서 열리는 도메인(FE `allowNavigation`)만 거부한다. 그 도메인은 외부 브라우저로 넘어가지 않고 앱 화면을 덮는다.
- 어드민 폼은 정해진 목록(`SystemNoticeLinkOption`)과 직접 입력을 함께 둔다. 목록에 노션 공지사항 목록 주소를 넣어 자주 쓰는 경우는 고르기만 하면 되게 한다.
- FE 는 `https` 외부 주소를 웹뷰 라우터에 넣지 않고 웹뷰 밖 브라우저로 연다(ditto-fe#66). 앱에서는 `location.assign`으로 이동시키면 Capacitor 가 `allowNavigation` 밖 호스트를 기본 브라우저로 넘긴다(iOS `UIApplication.open`, Android `ACTION_VIEW`). `window.open`은 iOS 에서 사용자 동작이 없으면 막힐 수 있어 푸시 탭에 쓰지 않는다. 웹 브라우저에서는 새 탭으로 연다.

## Consequences

- 얻음: 공지마다 노션 글, 이벤트 페이지, 앱 화면 어디로든 보낼 수 있다. 링크 없이 보낸 기존 공지는 그대로 앱만 열린다.
- 감수한 것: 외부 호스트를 막지 않아 어드민 계정이 털리면 전원에게 아무 링크나 보낼 수 있다. 대신 앱 세션과 분리된 외부 브라우저로만 열고, 보내기 확인창에 도메인을 띄우며, 이력에 링크와 발송자를 남긴다. 호스트 허용 목록이 필요해지면 `SystemNotice` 검증과 FE 판단 두 곳을 같이 좁힌다.
- 감수한 것: 오타 난 경로는 막지 못한다. 앱에 없는 경로면 FE 가 404 화면을 보인다. 공지는 되돌릴 수 없어 폼과 확인창에 고른 항목 이름과 전체 주소를 다시 보여 준다.
- 감수한 것: 서버가 FE `allowNavigation` 목록을 따로 들고 있다. FE 가 도메인을 늘리면 `SystemNotice`도 같이 고쳐야 한다.
- 배포 순서: 운영 DB 에 `ALTER` 를 먼저 실행한다(ddl-auto=validate). FE 가 나가기 전에 외부 주소를 붙인 공지를 보내면 앱이 무시한다(눌러도 반응 없음). 앱 경로 링크는 지금 FE 로도 열린다.

## Links

- 핵심 파일: `domain/.../notification/entity/SystemNotice.kt`, `api/.../notification/deeplink/NotificationDeepLinks.kt`, `api/.../admin/notice/SystemNoticeLinkOption.kt`.
- 문서: `docs/domains/notification.md` 시스템 공지 절.
