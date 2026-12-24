# ADR 0067 — refresh 쿠키를 앱 화면과 같은 호스트(ditto.pics)에서 심는다

- 상태: Accepted (2026-12-24)
- 근거: 이슈 #429 ("며칠 안 쓰다 열면 로그인이 풀린다" 제보), ditto-fe 짝 PR

## Context

앱은 `https://ditto.pics`(CloudFront)를 웹뷰로 띄우고, API는 `https://api.ditto.pics`(ALB)를 부른다. refresh 쿠키는 `api.ditto.pics`가 호스트 전용으로 심고 Max-Age는 14일이다.

운영 로그(2026-12-05 ~ 12-24)로 본 사실:

- refresh 성공 6,135건 중 발급 7일이 넘은 토큰으로 성공한 건이 없다(최대 6.96일). 서버는 14일까지 받는다.
- 최근 14일 refresh 실패 28건 중 25건이 `MISSING_COOKIE`다. 기기가 쿠키를 아예 보내지 않았다. FE는 이 응답(0001)을 세션 종료로 보고 토큰을 지운다.

WebKit ITP는 하위 도메인이 첫 화면과 IP 대역(IPv4 앞 16비트)이 다르면 그 응답이 심은 쿠키 수명을 7일로 자른다. `ditto.pics`는 3.168.x, `api.ditto.pics`는 3.34.x다. 앱의 90%가 iOS라, 7일 넘게 앱을 안 연 사람은 다음에 열 때 로그아웃된다. ADR 0034와 0060(회전 응답 유실)과는 다른 경로다.

검토한 대안:

- **`api.ditto.pics` 전체를 CloudFront 뒤로 옮겨 IP를 맞춘다**: 코드는 그대로지만 모든 API·웹소켓이 바뀐다. 두 호스트의 IP가 늘 같은 대역이라는 보장도 없다.
- **refresh 토큰을 네이티브 저장소에 두고 본문으로 보낸다**: 앱 업데이트가 필요하고, HttpOnly로 JS에서 숨기던 보호가 사라진다.
- **호스트 전용 쿠키를 `ditto.pics`에서만 심는다**: 이미 `api.ditto.pics`에 쿠키를 가진 기기를 옮길 방법이 없다. 그 사람들은 7일 쉬면 한 번 더 로그아웃된다.

## Decision

- CloudFront(`ditto.pics`)가 `/api/v1/users/auth/*`, `/api/v1/users/social-login/*`, `/api/v1/users/review-login`을 ALB로 넘긴다(캐시 없음, Host는 `api.ditto.pics`). FE는 이 요청들을 `ditto.pics`로 보낸다.
- 운영 refresh 쿠키에 `Domain=ditto.pics`를 붙인다(`COOKIE_DOMAIN`). 지금 `api.ditto.pics`에 쿠키를 가진 기기도 다음 refresh 한 번(FE가 `ditto.pics`에서 쿠키가 없으면 `api.ditto.pics`로 다시 시도)에 `ditto.pics`로도 가는 쿠키를 받는다. 그 뒤 refresh는 `ditto.pics`에서 받으니 7일 제한이 없다.
- 로그아웃 만료 쿠키에도 같은 Domain을 붙인다. Domain이 다르면 브라우저가 지우지 않는다.

## Consequences

- 얻음: iOS 앱을 7~14일 쉬어도 로그인이 유지된다.
- 비용: 쿠키가 `ditto.pics`의 모든 하위 도메인(`www`, `api`, 앞으로의 `alpha`)으로 간다. 모두 우리 것이고 Path(`/api/v1/users/auth`)·HttpOnly·Secure는 그대로다.
- 비용: 옛 `api.ditto.pics` 호스트 전용 쿠키는 지우지 않는다. FE는 `ditto.pics`에 쿠키가 없을 때만 `api.ditto.pics`로 가고, 그 쿠키는 길어야 7일 안에 사라진다. 그 전에 `api.ditto.pics`로 두 쿠키가 같이 가더라도, 옛 토큰은 새 토큰이 쓰이기 전까지 받아 주므로(ADR 0060) 세션이 끊기지 않는다.
- 배포 순서: BE(이 ADR) → CloudFront 경로 → FE. FE가 먼저 나가면 `ditto.pics`에 호스트 전용 쿠키가 생겨 Domain 쿠키와 겹친다.
- 확인: iPhone Safari Web Inspector에서 `refreshToken`의 만료가 +14일이고 Domain이 `.ditto.pics`인지 본다. 회전 로그에서 7일 넘은 토큰의 성공이 생기면 해결된 것이다.

## Links

- 핵심 파일: `api/.../config/auth/CookieProperties.kt`(`domain`), `RefreshTokenCookieFactory.kt`, `.aws/task-definition.json`(`COOKIE_DOMAIN`)
- 관련: [ADR 0034](0034-refresh-token-rotation-grace.md), [ADR 0060](0060-refresh-token-rotation-until-successor-used.md)
