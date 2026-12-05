# refreshtoken 도메인

리프레시 토큰(회원 세션 갱신용).

## 용어
`RefreshToken`(회원 ID + 토큰 값(UUID) + 회전 전 토큰 ID + 만료 일시). 회전 전 토큰 ID는 refresh로 발급한 토큰에만 있고, 로그인 발급이면 NULL이다.
- 회전 전 토큰: refresh에 쓰여 새 토큰을 발급해 준 토큰.
- 형제 토큰: 같은 회전 전 토큰에서 나온 다른 새 토큰. 회전 응답을 못 받은 기기가 회전 전 토큰으로 다시 와서 생긴다.

## 불변식
- `token` 유니크. 토큰 값은 UUID(`length = 36`).
- `isExpired(now)`는 `expiresAt < now`로 판정 — 만료 시각 이전까지만 유효.
- 회원당 토큰은 여러 개다(기기·로그인마다 발급). 로그아웃·제재·탈퇴는 `deleteAllByMemberId`로 회원 단위 전량 삭제한다.
- **회전**: refresh 때 회전 전 토큰은 그대로 두고 새 토큰에 회전 전 토큰 ID를 남긴다(`rotate`). 새 토큰이 한 번도 쓰이지 않았으면 회전 전 토큰이 원래 만료까지 다시 와도 새로 발급한다(응답 유실 대비).
- **정리**: 새 토큰으로 refresh가 성공하면 회전 전 토큰과 형제 토큰을 지운다(`deleteSupersededBy`, 형제는 id를 고른 뒤 PK로). 그 회원의 만료된 토큰도 같이 지운다(`deleteExpiredByMemberId`). 탈퇴·제재로 거부되면 지우지 않는다.
- **잠금 순서**: 만료 토큰 정리로 회원 범위를 먼저 잠그고, 쓰인 토큰을 잠가 다시 읽는다(`findWithLockById`). 그 사이 지워졌으면(로그아웃 등) 2001이다. [ADR 0060](../adr/0060-refresh-token-rotation-until-successor-used.md)

## 상태 전이
- 별도 상태 enum 없음. 생성(로그인 `create` 또는 회전 `rotate`) → (회전돼도 만료는 그대로) → 이 토큰에서 나온 새 토큰이 쓰이면 삭제, 또는 만료(`expiresAt` 경과) 뒤 다음 refresh 때 정리, 또는 회원 단위 삭제.

## 핵심 파일
- 엔티티: `domain/src/main/kotlin/com/ditto/domain/refreshtoken/entity/RefreshToken.kt`
- 리포지토리: `domain/src/main/kotlin/com/ditto/domain/refreshtoken/repository/` (+ `querydsl/`)
- 발급/갱신/로그아웃 흐름은 `docs/domains/auth.md` 참조.
