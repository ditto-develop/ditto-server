# ADR 0064 — 푸시에 소리·진동을 켠다 (iOS 기본 소리, Android 앱 채널)

- 상태: Accepted (2026-12-10)
- 근거: 운영 요청("푸시 때 진동도 울리게, 소리도 같이"), 이슈 #421

## Context

지금까지 FCM 메시지는 제목·본문과 우선순위만 실었다.

- iOS: `aps` 에 `sound` 가 없으면 배너만 뜨고 소리·진동이 없다. iOS 에는 진동만 켜는 필드가 없다 — 소리를 켜면 무음 모드에서 진동이 대신 온다.
- Android 8+: 소리·진동은 알림이 아니라 **알림 채널**에 붙는다. 채널을 지정하지 않아 FCM 기본 채널("기타")로 갔고, 이 채널은 진동을 켜지 않는다. 채널은 앱만 만들 수 있고, 한 번 만들면 앱이 설정을 바꿀 수 없다(사용자가 휴대폰 설정에서 바꾼다).

## Decision

- iOS: 모든 푸시의 `aps.sound` 를 `"default"`(시스템 기본 알림음)로 싣는다.
- Android: 모든 푸시를 채널 `ditto_default` 로 보낸다. 채널은 앱(ditto-fe `localNotifications.ts` 의 `PUSH_CHANNEL_ID`)이 로그인 직후, 디바이스 토큰을 등록하기 전에 만든다 — 진동 켬, 중요도 DEFAULT(소리 남, 화면 위 팝업 없음), 소리는 시스템 기본.
- 채널이 없는 Android 7 이하를 위해 `defaultSound`·`defaultVibrateTimings` 도 켠다. 8+ 에서는 채널 설정이 이긴다.
- 알림 종류(채팅·매칭·알림 센터)를 채널로 나누지 않는다. 지금은 모두 같은 소리·진동이다.

## Consequences

- 얻음: 앱이 꺼져 있을 때도 푸시가 소리·진동으로 온다. 앱이 떠 있을 때의 배너(ditto-fe 로컬 알림)도 같은 채널·소리를 쓴다.
- 앱 업데이트가 필요 없다 — 채널 생성 API 는 이미 설치된 `@capacitor/local-notifications` 에 있고, 앱이 ditto.pics 를 그대로 띄운다.
- 배포 순서와 무관하다: 채널이 아직 없는 기기로 `ditto_default` 를 보내면 FCM 이 기본 채널로 떨어뜨린다(지금과 같은 동작).
- 감수한 것: 채널의 진동·중요도를 나중에 바꾸려면 채널 id 를 새로 만들어 서버·앱 둘 다 바꿔야 한다. 사용자가 이미 꺼 둔 설정은 새 채널로 옮겨지지 않는다.
- 감수한 것: 종류별로 소리를 다르게 하거나 채팅만 끄게 하려면 채널을 나눠야 한다(후속).

## Links

- 핵심 파일: `infrastructure/.../fcm/firebase/FcmMessageComposer.kt`, ditto-fe `src/shared/lib/native/localNotifications.ts`.
