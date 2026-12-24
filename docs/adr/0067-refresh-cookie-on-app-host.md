# ADR 0067 — refresh 쿠키를 앱 화면과 같은 호스트(ditto.pics)에서 심는다

- 상태: Accepted (2026-12-24)
- 근거: 이슈 #429 ("며칠 안 쓰다 열면 로그인이 풀린다" 제보), ditto-fe `fix/auth-same-host`

## Context

앱은 `https://ditto.pics`(CloudFront)를 웹뷰로 띄우고, API는 `https://api.ditto.pics`(ALB)를 부른다. refresh 쿠키는 `api.ditto.pics`가 그 호스트 전용으로 심고, Max-Age는 14일이다.

운영 로그(2026-12-05 ~ 12-24)로 본 사실:

- refresh 성공 6,135건 중 발급 7일이 넘은 토큰으로 성공한 건이 없다(최대 6.96일). 서버는 14일까지 받는다.
- 최근 14일 refresh 실패 28건 중 25건이 `MISSING_COOKIE`다. 기기가 쿠키를 아예 보내지 않았다. FE는 이 응답(코드 0001, 쿠키 없음)을 받으면 세션이 끝났다고 보고 토큰을 지운다.

iOS 웹뷰(WebKit)에는 추적 방지 기능(ITP)이 있다. 앱이 띄운 화면의 호스트와 IP 앞 두 자리(예: 3.168)가 다른 하위 도메인이 쿠키를 심으면, 서버가 정한 수명과 상관없이 7일로 줄인다. `ditto.pics`는 3.168.x, `api.ditto.pics`는 3.34.x다. refresh 요청의 90%가 iOS라, 7일 넘게 앱을 안 연 사람은 다음에 열 때 로그아웃된다. 회전 응답을 잃어 끊기던 문제(ADR 0034·0060)와는 원인이 다르다.

검토한 대안:

- **`api.ditto.pics` 전체를 CloudFront 뒤로 옮겨 IP를 맞춘다**: 코드는 그대로지만 모든 API와 웹소켓이 바뀐다. 두 호스트의 IP가 늘 같은 대역이라는 보장도 없다.
- **refresh 토큰을 네이티브 저장소에 두고 본문으로 보낸다**: 앱 업데이트가 필요하고, HttpOnly로 JS에서 숨기던 보호가 사라진다.
- **호스트 전용 쿠키를 `ditto.pics`에서만 심는다**: 이미 쿠키를 가진 기기는 `api.ditto.pics`로 refresh해야 하는데, 그 응답은 `ditto.pics` 전용 쿠키를 심을 수 없다. 그 사람들은 7일 쉬면 한 번 더 로그아웃된다. Domain 쿠키만 두 호스트에 함께 간다.

## Decision

- CloudFront(`ditto.pics`)가 `/api/v1/users/auth/*`, `/api/v1/users/social-login/*`, `/api/v1/users/review-login`을 ALB로 넘긴다. 캐시는 끄고, 쿠키와 헤더(Authorization, X-API-Key 등)는 모두 넘긴다. Host는 `api.ditto.pics`로 둔다. ALB가 Host로 라우팅하기 때문이다. FE는 이 요청들을 `ditto.pics`로 보낸다.
- 운영 refresh 쿠키에 `Domain=ditto.pics`를 붙인다(`COOKIE_DOMAIN`). 로그아웃 만료 쿠키도 같은 Domain으로 보낸다. Domain이 다르면 브라우저가 지우지 않는다.
- `api.ditto.pics`로 바로 온 요청(CloudFront 헤더 `X-Amz-Cf-Id`가 없음)에 응답할 때는, 옛 호스트 전용 쿠키를 지우는 `Set-Cookie`도 함께 보낸다. 남겨 두면 `api.ditto.pics`로 가는 요청에 두 쿠키가 같이 간다. 이름과 Path가 같으면 브라우저는 먼저 만든 옛 쿠키를 앞에 두고 `@CookieValue`는 첫 번째를 읽는다. 옛 토큰이 이미 지워졌으면 2001로 끊긴다.
- 기존 기기 옮기기(FE):
  1. `ditto.pics`에 쿠키가 없으면(0001) `api.ditto.pics`로 다시 refresh한다. 그 응답이 Domain 쿠키를 심고 옛 쿠키를 지운다.
  2. 그 Domain 쿠키도 `api.ditto.pics`가 심었으니 7일 제한을 받는다. 그래서 FE는 곧바로 `ditto.pics`로 한 번 더 refresh해 제한 없는 쿠키를 받는다.

## Consequences

- 얻음: iOS 앱을 7~14일 쉬어도 로그인이 유지된다.
- 비용: 쿠키가 `ditto.pics`의 모든 하위 도메인(`www`, `api`, 앞으로의 `alpha`)으로 간다. 모두 우리 것이고, Path(`/api/v1/users/auth`)·HttpOnly·Secure는 그대로다.
- 비용: `X-Amz-Cf-Id`는 클라이언트가 꾸밀 수 있다. 그래도 옛 쿠키를 안 지울 뿐이라 해가 없고, 권한 판단에는 쓰지 않는다.
- 배포 순서: BE(이 ADR) → CloudFront 경로 → FE. FE가 먼저 나가면, Domain 설정이 없는 BE가 `ditto.pics`로 응답하면서 `ditto.pics` 전용 쿠키를 심는다. 그러면 이름이 같은 Domain 쿠키와 겹친다. BE만 되돌릴 때(`COOKIE_DOMAIN` 제거)도 같은 일이 생기니, FE를 먼저 되돌린다.
- 확인 방법:
  - iPhone Safari Web Inspector에서 `refreshToken`의 만료가 +14일이고 Domain이 `.ditto.pics`인지 본다. 브라우저는 Domain 앞에 점을 붙여 보여 준다.
  - CloudWatch에서 본다:
    - `refresh 회전` 로그의 `edge=cf` 비율이 앱 호스트 경유 비율이다.
    - `edge=direct` 회전이 0으로 줄면 옛 쿠키 재시도가 끝난 것이다.
    - `usedTokenAgeH > 168`인 성공이 생기면 7일 제한이 풀린 것이다.

## Links

- 핵심 파일:
  - `api/.../config/auth/CookieProperties.kt`(`domain`), `RefreshTokenCookieFactory.kt`(`expireHostOnlyCookieOnApiHost`, 처리 중인 요청을 RequestContextHolder 로 읽는다)
  - `api/.../config/logging/CloudFrontRequest.kt`, `RequestIdFilter.kt`(`edge` MDC)
  - `.aws/task-definition.json`(`COOKIE_DOMAIN`)
- 관련: [ADR 0034](0034-refresh-token-rotation-grace.md), [ADR 0060](0060-refresh-token-rotation-until-successor-used.md)
