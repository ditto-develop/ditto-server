# chat (채팅)

1:1(→그룹 확장 예정) 채팅. 매칭 성사 시 방 생성 → REST 조회(과거 페이징) + STOMP 실시간 송수신.

## 용어
- `ChatRoom` — 채팅방. `source_type`(PERSONAL/GROUP) + `source_id`(원본 매칭 ID). 매칭당 1개(unique).
- `ChatRoomMember` — 방 참여자 + `last_read_message_id`(회원별 읽음 커서) + `left_at`(이탈 시각, 참여 중이면 NULL) + `hidden_at`(내 목록에서 숨긴 시각, 보이면 NULL). `hasRead(messageId)`가 읽음 판단의 기준이다.
- `ChatMessage` — 방 메시지. `id`(단조 증가)가 정렬·커서 페이징 키. `sender_id`는 서버가 만든 첫 대화 힌트(`QUIZ_HINT`)만 NULL 이다. `parent_message_id`는 답장이 인용한 같은 방 메시지(답장이 아니면 NULL, [답장](#답장-fe-계약)).
- `ChatQuizCard` — 방에 올라간 질문 카드(방·문항당 1개). `ChatQuizHint` — 방의 첫 대화 힌트 표시(방당 1개).
- `ChatPeriod` — 채팅이 열려 있는 주말 구간(금 00:00 ~ 월 00:00). 값 객체.
- `ChatRoomStatus`(SCHEDULED/ACTIVE/ENDED), `ChatEndReason`(EXPIRED/USER_ENDED/INSUFFICIENT_MEMBERS).
- destination — 전송 `/pub/chat/rooms/{roomId}`, 구독 `/sub/chat/rooms/{roomId}`. 구독 토픽에는 메시지 프레임과 READ·QUIZ_CARD_REJECTED 이벤트가 흐른다([STOMP 프레임](#stomp-프레임-fe-계약)).

## 생명주기
```text
SCHEDULED ──개방 시각 도달──> ACTIVE ──만료 또는 사용자 종료──> ENDED
    └────────── 열리지 못한 채 기한이 지남 / 사용자 종료 ──────────┘
```
- **일반 매칭(1:1·그룹) 채팅 기간은 금요일 00:00 개방 ~ 월요일 00:00 종료, 72시간이다.** 단 1:1 방은 수락 즉시 연다(아래). 재매칭은 월~수에 연다(아래). 기간 계산은 `ChatPeriod` 한 곳에만 둔다 — 여러 곳에서 각자 계산하면 "그 주말이 언제인가"의 정의가 갈라진다.
- **일반 매칭 방**은 주말이 시작된 뒤 만들어져도 다음 주로 미루지 않고 진행 중인 주말에 합류한다(`weekendOf`, 생성 즉시 `ACTIVE`) — 수락 즉시 대화할 수 있어야 한다.
- **1:1 방은 주말 전(목요일)에 수락해도 그 자리에서 연다**(#399, [ADR 0057](../adr/0057-one-to-one-chat-opens-on-acceptance.md)). 개방 시각을 수락 시각으로 당기고(`ChatPeriod.openedBy`) 닫는 시각은 그 주 월 00:00 그대로다. #399 이전에 금요일 개방으로 예약된 1:1 방은 스케줄러가 다음 주기에 열며 개방 시각을 연 시각으로 당긴다. 그룹 방은 금요일까지 `SCHEDULED`다.
- **재매칭 방**은 주말이 아니라 **월 00:00 ~ 목 00:00**에 연다(`rematchFrom`, [ADR 0058](../adr/0058-rematch-chat-opens-on-weekdays.md)). 월~수 성사는 곧바로 열고, 목~일 성사는 다음 월요일에 연다. 배경은 [rematch 도메인](rematch.md).
- **이미 닫힌 창으로는 방을 만들지 않는다.** 만들면 개방 시각이 지났으므로 `ACTIVE`로 태어난 뒤 만료 스케줄러가 곧바로 끝낸다. `weekendOf`는 과거 시각으로 부르면 닫힌 구간을 돌려주므로, 방을 만드는 쪽은 만드는 시점으로 부른다. `rematchFrom`은 닫힌 구간을 돌려주지 않는다.
- `expires_at`은 **불변이 아니다** — 상호 동의 연장(#121)으로 뒤로 밀린다. 다만 값이 없는 방은 허용하지 않는다(NULL이면 만료 스케줄러가 못 잡아 영영 끝나지 않고, 그러면 평가도 열리지 않는다).
- `ACTIVE → ENDED`는 **한 번만 일어난다.** 엔티티 명령(`expire`·`endByUser`·`open`)은 조건이 맞을 때만 호출해야 하고, 이미 끝난 방을 다시 끝내려 하면 `check`로 막는다 — 조용히 넘기면 최초 종료 시각·사유가 덮여 "언제 왜 끝났는지"가 사라진다. 재요청을 성공으로 답하는 멱등 처리는 서비스가 `isEnded`를 먼저 보고 한다(불변식은 엔티티, 재시도 대응은 서비스).
- **상태를 바꾸는 모든 경로는 방 행을 `PESSIMISTIC_WRITE`로 잠근 뒤 상태를 다시 확인하고 전이한다** — 사용자 종료뿐 아니라 만료 스케줄러·예약 개방도 마찬가지다. `check`는 프로세스 안에서만 유효해서 겹친 요청이 **둘 다 통과**하고, Hibernate 가 전 컬럼 UPDATE 를 날리므로 잠금 없이 읽은 스냅샷이 그 사이 커밋된 종료를 통째로 덮는다(끝난 방이 `ACTIVE`로 되살아난다). 그래서 스케줄러의 후보 조회는 엔티티가 아니라 **ID만** 가져온다(ADR 0011 의 재매칭과 같은 문제).
- **어드민 시각 오버라이드는 상태 전이 판단과 일반 매칭 방 생성에 적용한다**(#146, #218). 스케줄러(개방·마감·종료 임박 알림)는 오버라이드를 따른다 — 접근 검사가 시각이 아니라 `status`를 보므로 여기가 실제 시각을 쓰면 시각을 채팅 요일로 맞춰도 방이 열리지 않는다.
- **1:1·그룹 방의 기간(`opens_at`·`expires_at`)도 서버 시각으로 잡는다**(#218). 생성과 판단이 다른 시계를 보면, 오버라이드가 미래 주(예: 다음 주 목요일)일 때 수락한 방이 실제 주말로 저장되고 스케줄러가 곧바로 마감해 평가까지 연다 — 매칭 기간을 미래 주로 검증할 수 없었다. 대가로 **오버라이드를 켠 동안 만든 방은 오버라이드 주로 저장되어**, 끄면 미래 주 방은 그날까지 열리지 않고 과거 주 방은 곧바로 마감된다. dev 검증 데이터에만 생긴다.
- **사용자 종료·나가기 시각(`ended_at`·`left_at`)도 서버 시각이다**(#405). 시크릿 매칭이 방이 끝난 시각을 라운드 시각과 비교해서, 실제 시각으로 찍으면 QA 에서 시각을 옮겼을 때 라운드 앞뒤가 어긋난다([ADR 0059](../adr/0059-secret-round-after-chat-room-ended.md)). 나간 사람의 평가 열기와 방 종료로 닫히는 투표 마감도 같은 시각을 쓴다. 멤버가 직접 마감한 투표와 메시지 시각(`createdAt`)은 실제 시각이라, dev 에서 오버라이드를 켜면 QA 콘솔 방 화면의 종료 시각과 메시지 시각이 다르게 보일 수 있다.
- 재매칭 방 예약은 여전히 실제 시각으로 구간(`opens_at`)을 잡는다(`RematchChatRoomOpener`). 바로 열지(`ACTIVE`/`SCHEDULED`)와 성사 알림 문구는 같은 주기의 개방과 어긋나지 않게 서버 시각으로 정한다(#401).
- 그 대가로 **오버라이드를 `expires_at` 이후로 옮기면 그 방들이 마감되고 되돌릴 수 없다.** 시각 오버라이드로 종료·평가 개방 흐름을 확인하려면 감수해야 한다.
- 사용자 종료는 **두 사람만 있는 방에서만** 가능하다(`PERSONAL`·`REMATCH`). 그룹은 한 명이 나가도 남은 사람들의 대화가 이어져야 해 막는다. 그래서 검사는 "1:1인가"가 아니라 "그룹인가"로 둔다 — 두 사람 방이 늘어날 때 자동으로 허용된다.
- **그룹은 개별 이탈(`POST /leave`)로 나간다.** 이탈은 행 삭제가 아니라 `chat_room_member.left_at` 소프트 컬럼이다 — 행을 지우면 읽음 커서·`matchCount`·과거 SYSTEM 메시지의 `senderId` 해석 근거가 사라진다. **잔여 2명까지는 방을 유지**하고 1명만 남는 순간 해체한다(`INSUFFICIENT_MEMBERS`). 두 사람 방의 leave 는 종료와 같은 뜻이라 `end`와 같은 전이를 탄다. 동시 이탈 경합은 방 행 잠금으로 직렬화한다 — 멤버 행을 바꾸지만 잠그는 대상이 방 행인 이유는 "잔여 인원 카운트 + 해체 판정"이 방 단위의 원자적 결정이기 때문이다.
- **나간 방은 그 사람에게 보이지 않는다.** 목록에서 빠지고(`getMyRooms`), 메시지·투표 조회도 `validateMember`가 이탈자를 거부한다. 예전에는 읽기 전용으로 남겼는데, 메시지 커서 조회에 `left_at` 컷오프가 없어 **나간 뒤 남은 사람들이 나눈 대화까지 계속 읽혔다.** 컷오프를 경로마다 두는 대신 방 자체를 감춘다 — "어디까지 보여줄지"를 되풀이해 정하지 않아도 되고 목록과 결과가 어긋나지 않는다(이슈 #196). `chat_room_member` 행은 그대로 남는다(읽음 커서·`matchCount`·과거 SYSTEM 메시지 해석 근거).
- 열린(`ACTIVE`) 그룹 방에서 나가면 방은 이어져도 나간 사람의 평가는 그 순간 열린다(`ChatLeaveResult.hasLeftOpenRoom` → `EndedChatReviewOpener.openForLeaver`). 개방 전에 나간 사람은 방이 끝날 때 받는다. 규칙은 [review 도메인](review.md).
- 사용자 종료는 그 요청이 **실제로 끝냈을 때만** 종료 SYSTEM 메시지를 발행하고 평가를 연다(`EndedChatReviewOpener`). 상대 화면이 즉시 바뀌어야 하는데 종료된 방은 재구독이 막혀 나중에 따라잡을 수 없다. 만료 마감은 클라이언트가 `expiresAt` 카운트다운으로 알 수 있어 발행하지 않는다.
- `end_reason`은 실제로 구분해서 쓰는 값만 둔다(`EXPIRED`·`USER_ENDED`·`INSUFFICIENT_MEMBERS`). 상대 차단을 동반한 종료(Figma `강제 종료` 버튼 = 상대 차단)는 차단 기능을 만들 때 값을 추가한다.
- **그룹 방의 기본 이름은 저장하지 않고 유도한다.** `chat_room`에 이름 컬럼이 없다 — 그룹 방은 `source_id`가 `group_match.id`라 `GroupMatch.quizSetId` → `QuizSet.title`로 이어진다. 응답의 `roomName`이 그 값이고 1:1·재매칭은 null이다. 컬럼을 두면 퀴즈 주제가 바뀔 때 두 값이 어긋난다. 목록 조회는 방마다 타지 않고 두 번의 일괄 조회로 모은다(N+1 금지).
- **"누가 나갔는지"는 `chat_room`에 두지 않는다.** 나갈 때 남기는 `SYSTEM` 메시지의 `sender_id`가 그 사실을 들고 있고, 조회자가 자기 ID와 비교해 "상대방이 채팅을 종료했습니다"를 렌더링한다. 조회자에 따라 값이 달라지는 표현(`SELF_LEFT`/`PARTNER_LEFT`)을 저장하지 않으면서, 그룹의 멤버 이탈도 같은 메커니즘으로 커버된다.
- **개방 전 방도 읽기 전용이다.** 전송·이미지 URL 발급·STOMP 구독은 `CHAT_ROOM_NOT_OPENED`(7005)로 막는다 — 그룹 성사는 주중에도 일어나 방이 며칠간 `SCHEDULED`로 존재하는데(1:1 은 #399 부터 수락 즉시 열린다), 그 사이 대화가 오가면 "금~일 72시간"이 클라이언트 렌더링 규칙에 불과해진다. 방 목록·메시지 조회·읽음은 허용해 "금요일에 열려요"를 보여줄 수 있게 한다. **종료 후와 다른 코드를 쓰는 이유**는 클라이언트가 두 상태를 가려 보여줘야 하기 때문이다.
- **끝난 방은 내 목록에서만 감출 수 있다**(`DELETE /api/v1/chat/rooms/{roomId}`, `chat_room_member.hidden_at`). 목록(`getMyRooms`)에서만 빠지고 메시지 조회는 그대로 되며, 상대 화면과 안읽음·투표 집계에는 아무 영향이 없다. 이탈과 컬럼을 나눈 이유가 이것이다 — `left_at`에 담으면 감췄을 뿐인 사람이 나간 사람으로 집계된다. 진행 중인 방은 `CHAT_ROOM_NOT_ENDED`(7006)로 막는다: 감춘 뒤 새 메시지가 와도 목록에 다시 뜨지 않아 대화를 놓친다. 뒤집어 말하면 끝난 방은 새 메시지가 올 수 없어 되살릴 경로(unhide)가 없어도 된다(이슈 #201).
- **종료된 방은 읽기 전용이다.** 전송·이미지 URL 발급·STOMP 구독은 `CHAT_ROOM_ENDED`(7004)로 막고, **조회와 읽음 처리는 허용한다** — 지난 대화와 평가 안내를 봐야 하기 때문이다. 내가 나간 방과는 다르다: 방이 끝난 것이지 내가 빠진 것이 아니라 계속 보인다. 그래서 접근 검증이 둘로 갈린다: 대화를 이어가는 경로는 `ChatRoomAccessChecker.validateActiveMember`, 읽기만 하는 경로는 `validateMember`.

## SYSTEM 메시지 (FE 계약)

`messageType = SYSTEM`인 메시지의 `content`에는 **완성된 문장이 아니라 사건 코드**가 들어간다. 같은 사건이라도 보는 사람에 따라 문구가 달라지기 때문이다 — 1:1에서 나간 본인에게 "상대방이 채팅을 종료했습니다"는 거짓이고, 그룹은 "○○님이 나갔습니다"처럼 닉네임을 붙여야 한다. 표시 문구는 `senderId`와 방 유형을 아는 클라이언트가 만들며, 그래서 문구·닉네임이 바뀌어도 과거 메시지가 낡지 않는다.

| 코드 | 사건 | `senderId` | 방 |
|---|---|---|---|
| `USER_LEFT` | 참여자가 채팅을 종료함 (두 사람 방) | 나간 회원 | 끝남 |
| `MEMBER_LEFT` | 그룹 멤버가 방을 나감 | 나간 회원 | **계속됨** |
| `INSUFFICIENT_MEMBERS` | 이탈로 잔여 1명이 되어 자동 해체됨 | 마지막 이탈자 | 끝남 |
| `VOTE_CREATED:{voteId}` | 만남 투표가 만들어짐 | 만든 회원 | 계속됨 |
| `VOTE_CLOSED:{voteId}` | 만남 투표가 마감됨 | 마감한 회원 | 계속됨 |

`USER_LEFT`와 `MEMBER_LEFT`를 나누는 이유: 재사용하면 같은 코드가 1:1에서는 "방이 끝났다", 그룹에서는 "방은 계속된다"로 정반대를 뜻해 과거 메시지를 되짚어 해석할 수 없어진다. 해체 시에는 `MEMBER_LEFT` + `INSUFFICIENT_MEMBERS`가 연달아 발행된다.

투표 코드만 `코드:voteId` 접미가 붙는다 — 클라이언트가 배너·카드에서 상세를 재조회하려면 voteId 가 필요해서다(콜론 split 한 번).

값 추가 전용이다 — 채팅 연장([#121](https://github.com/ditto-develop/ditto-server/issues/121)) 등은 해당 기능을 만들 때 코드를 추가한다.

## 퀴즈 메시지 (IMP-1, FE 계약)

서버 기능 플래그 `QUIZ_CHAT`으로 공개했고(2026-11), 공개를 마쳐 플래그는 지웠다([ADR 0051](../adr/0051-server-feature-flags.md)). 지금은 늘 켜져 있다.

| 유형 | 누가 | `content` (JSON 문자열, 암호화 저장) | 안 읽음·푸시 |
|---|---|---|---|
| `QUIZ_HINT` 첫 대화 힌트 | 서버. `senderId` = null | `{"quizId","kind","question","answer","hintQuestion"}` — `kind`: `SAME`·`DIFFERENT`(1:1), `UNANIMOUS`·`SPLIT`(그룹). `answer`는 SAME·UNANIMOUS 만 | 세지 않는다. 메시지별 `unreadCount`도 SYSTEM 처럼 0. 방 목록 안 읽음 수에서도 뺀다. 푸시·알림 센터 없음(같은 순간 '채팅방 오픈' 알림이 나간다) |
| `QUIZ_CARD` 질문 카드 | 회원 | 1:1 `{"quizId","question","choices":[{"choiceId","content"}],"senderChoiceId","peerChoiceId","hintQuestion"}` / 그룹 `{"quizId","question","choices":[{"choiceId","content","count"}],"hintQuestion"}` | 일반 메시지와 같다. 푸시 본문 "질문을 보냈어요." |

- **첫 대화 힌트는 방이 `ACTIVE`가 되는 순간 1회** 남는다. 생명주기 스케줄러가 개방 직후 "열려 있는데 힌트가 없는 방"을 찾아 만든다 — 예약 개방된 방은 같은 주기, 주말 중 수락으로 처음부터 열린 방은 다음 주기(1분 안)다. 방당 1개는 `chat_quiz_hint` 유니크가 보장하고, 고를 문항이 없던 방(원본 매칭이 지워진 QA 방 등)도 메시지 없이 표시를 남겨 다시 집지 않는다.
- 기능을 처음 켤 때 이미 열려 있던 방에는 빈 표시를 남겼다(`QuizChatEnableListener`, 플래그 폐기 때 삭제) — 대화 중인 방에 힌트가 끼어들지 않게. 그 표시는 그대로 남아 그 방들은 대상이 아니다.
- 힌트 단계가 실패해도 같은 주기의 마감·평가 개방·알림은 그대로 돈다(스케줄러가 격리한다).
- QA: 콘솔 방 화면이 힌트 상태와 이유(대기·만듦·빈 표시)를 보여 주고, [힌트 다시 만들기]가 표시·메시지를 지워 다음 주기에 다시 만들게 한다.
- 힌트 선정: 1:1 은 같은 답 중 그 답의 전체 비율(마감 스냅샷)이 가장 낮은 문항(SAME), 없으면 첫 문항(DIFFERENT). 그룹은 만장일치 중 비율이 가장 낮은 문항(UNANIMOUS), 없으면 인원 차가 가장 작은 문항(SPLIT). 동률은 문항 순서. 기준 멤버는 열리는 순간 남아 있는 사람이고, 늦게 합류한 사람은 이미 남은 힌트를 본다.
- **질문 카드는 기존 전송 목적지로 한 프레임에** 보낸다: `{ "messageType": "QUIZ_CARD", "quizId", "content": "덧붙인 한마디(빈 문자열 허용)" }`. 서버가 한 트랜잭션에서 카드 → 한마디 순으로 저장하고 둘 다 브로드캐스트한다 — 순서를 서버가 정한다. 카드 내용은 서버가 만든다(클라이언트 값을 안 믿는다). 그 방의 퀴즈셋 문항이어야 하고 방이 `ACTIVE`여야 한다.
- 같은 방에 같은 문항은 한 번만 올라간다(`chat_quiz_card` 유니크). 전송은 방 행을 먼저 잠가 같은 문항 동시 전송도 줄을 세운다. 이미 올라온 문항이면 카드는 버리고 한마디만 저장한 뒤, 보낸 사람에게 `QUIZ_CARD_REJECTED`(7007) 이벤트를 보낸다. 한마디는 이미 저장됐으므로 FE 는 다시 보내지 않는다.
- 힌트·카드는 **보낸 시점 값으로 굳는다.** 나중에 문항 문구가 바뀌어도 이미 남은 메시지는 그대로다.
- **클라이언트가 보낼 수 있는 유형은 `TEXT`·`IMAGE`·`QUIZ_CARD`뿐이다**(`ChatMessageType.CLIENT_SENDABLE`). 그 밖은 `CHAT_MESSAGE_TYPE_NOT_SENDABLE`(7010). 예전에는 `SYSTEM`도 보낼 수 있어 사건(`USER_LEFT` 등)을 위조할 수 있었다.
- 카드 오류: 방의 퀴즈셋 문항이 아님 `QUIZ_NOT_IN_ROOM`(7011), `quizId` 없음 `BAD_REQUEST`(0001), 방의 퀴즈셋을 못 찾음 `CHAT_ROOM_QUIZ_SET_NOT_FOUND`(7012).

## 대화방 답변 보기 (IMP-1)

- 1:1·재매칭: `GET /api/v1/chat/rooms/{roomId}/quiz-compare` — 두 사람의 문항별 답(상대 선택 포함, [ADR 0052](../adr/0052-pair-room-answer-compare.md)). 재매칭은 원래 그룹 퀴즈 기준. 그룹: `GET /quiz-distribution` — 남아 있는 멤버의 선택지별 인원만.
- **방이 생긴 뒤부터 끝나기 전까지만** 보인다. 끝난 방 7004, 상대 탈퇴·차단 7008, 방 유형이 맞지 않으면 7009, 방의 퀴즈셋을 못 찾으면 7012. 개방 전(`SCHEDULED`)에도 보이고 `canSendCard=false` + `chatOpensAt`으로 딤드 버튼을 그린다.
- 비율은 그 주 전체 완주자 기준 마감 스냅샷이다([quiz 도메인](quiz.md) "퀴즈 기록·통계"). 그룹 분포는 방 멤버 기준 실시간 인원이다.

## 답장 (FE 계약)

카카오톡처럼 메시지를 길게 눌러 인용하고 답한다(#403). 말풍선 모양은 FE 몫이고, 서버는 답장 관계를 저장하고 원문 미리보기와 원문 위치 불러오기를 준다.

| 구분 | 허용 유형 |
|---|---|
| 답장 메시지 | `TEXT`·`IMAGE` |
| 인용할 원문 | 같은 방의 `TEXT`·`IMAGE`·`QUIZ_CARD` |

- **보내기**: 기존 전송 프레임에 `parentMessageId`를 붙인다. `{ "messageType": "TEXT", "content": "저도요", "parentMessageId": 10 }`.
  - 원문이 다른 방·없는 메시지·`SYSTEM`·`QUIZ_HINT`면 `CHAT_MESSAGE_NOT_REPLYABLE`(7013), 질문 카드에 붙이면 `BAD_REQUEST`(0001)로 거부한다.
  - **STOMP 전송 거부는 아직 앱에 오지 않는다.** 전송 실패 응답은 로드맵이다(`docs/plans/fe-request.md`). 거부된 답장은 앱에서 말없이 사라진다.
- **받기**: 메시지 응답(REST 조회·STOMP 브로드캐스트)의 `parentMessage`에 원문 `{id, senderId, messageType, content, imageUrl}`이 실린다. 사진 원문은 `imageUrl`에 열람 URL, 질문 카드 원문은 `content`에 카드 JSON 그대로다. 보낸 사람 이름은 FE 가 `senderId`로 그린다. 방 목록의 `lastMessage`에는 싣지 않는다(항상 null).
- **원문으로 이동**: 원문이 이미 불러온 범위 안이면 부르지 않고 스크롤만 한다. 밖이면 `GET /api/v1/chat/rooms/{roomId}/messages?cursor={화면에서 가장 오래된 메시지 id}&fromMessageId={parentMessage.id}`로 원문부터 그 앞까지 한 번에 받는다. `size`는 무시하고 최대 1000개다.
  - 응답에 `id == fromMessageId`인 메시지가 없으면(1000개 초과) 같은 `fromMessageId`에 `cursor=nextCursor`를 붙여 다시 부른다.
  - 이 응답의 `nextCursor`도 평소처럼 "있으면 더 과거가 있다"로 쓰면 된다.
- 필드 추가만이라 FE 가 모르는 채로 서버를 먼저 배포해도 화면이 깨지지 않는다. 옛 FE 에는 답장이 인용 없는 일반 메시지로 보인다.

## 언급 (FE 계약)

그룹 방에서 `@`로 참여자를 골라 부른다(#444, [ADR 0071](../adr/0071-chat-mentions-with-message.md)).

- **보내기**: 기존 전송 프레임에 `mentions`를 붙인다. `{ "messageType": "TEXT", "content": "@수민 안녕", "mentions": [{ "memberId": 7, "start": 0, "end": 3 }] }`.
  - 위치는 보낸 `content` 기준 UTF-16 단위다(JavaScript 문자열 위치와 같다). `start`는 `@`의 위치, `end`는 닉네임 바로 다음 위치다. 답장(`parentMessageId`)과 함께 쓸 수 있다.
  - 고르지 않고 직접 친 `@닉네임`이나 이메일 주소는 언급이 아니다. 알림도 없다.
- **쓸 수 없는 언급은 빼고 메시지는 보낸다.** 전송 거부가 앱에 닿지 않아서, 거부하면 상대가 막 나간 순간에 보낸 메시지가 말없이 사라진다. 빼는 경우는 아래와 같고 `쓸 수 없는 언급을 뺌:` 로그가 남는다.
  - 나, 나간 사람, 그 방에 없는 회원
  - 그 자리의 글자가 `@` + 지금 닉네임과 다름, 위치가 본문을 벗어남, 같은 자리의 중복
  - 메시지당 20개(`ChatMention.MAX_PER_MESSAGE`)를 넘는 뒤쪽 언급
  - 그룹 방 TEXT 가 아닌 메시지의 언급 전부(로그 없음)
- **받기**: 메시지 응답(REST 조회·STOMP 브로드캐스트)의 `mentions`에 같은 모양으로 실린다. 위치는 저장된 `content`(앞뒤 공백을 뗀 것) 기준이다. 없으면 빈 배열이다. 보낸 뒤 닉네임을 바꿔도 본문과 위치는 그대로다.
- **닉네임은 회원끼리 겹치지 않는다**(`member.nickname` 유니크). 같은 이름을 구분할 표시가 따로 필요 없다.
- **알림**: 언급된 사람은 새 메시지 알림 대신 "○○님이 나를 언급했어요"를 한 번 받는다. 규칙은 [notification](notification.md) "언급 알림".
- 필드 추가만이라 옛 앱은 본문만 읽는다.

## STOMP 프레임 (FE 계약)

구독 토픽 `/sub/chat/rooms/{roomId}`에는 메시지·READ·카드 거부 세 종류의 프레임이 흐른다. 클라이언트는 `type` 유무로 가른다 — 메시지 프레임에는 `type`이 없고 `messageType`이 있다.

| 프레임 | 페이로드 | 언제 |
|---|---|---|
| 메시지 | `ChatMessageResponse`(REST 메시지 조회와 같은 모양, `unreadCount` 포함) | 전송·SYSTEM 사건(종료·이탈·투표) 직후 |
| READ 이벤트 | `{ "type": "READ", "roomId", "memberId", "previousLastReadMessageId", "lastReadMessageId" }` | `POST /read`로 그 회원의 커서가 **실제로 전진**했을 때 |
| 카드 거부 이벤트 | `{ "type": "QUIZ_CARD_REJECTED", "roomId", "memberId", "quizId", "code": "7007", "message" }` | 이미 올라온 문항을 카드로 다시 보냈을 때. 개인 큐가 없어 방 토픽으로 보내고 `memberId`가 자기인 수신자만 토스트를 띄운다 |

- READ 이벤트는 **저장하지 않는다.** 읽음의 원본은 `chat_room_member.last_read_message_id`이고, 재접속하면 메시지 조회의 `unreadCount`가 최신 상태를 준다. 그래서 유실돼도 재조회로 복구된다.
- **이탈자의 읽음은 발행하지 않는다.** 이탈자는 `unreadCount`에 세지 않으므로 이벤트가 나가면 수신 측이 하나 더 뺀다. 커서는 기록한다 — 이탈자는 이제 방을 조회할 수 없어 이 경로로 들어올 일이 없지만, 나가기 직전에 들어온 요청이 커서를 되돌리지 않게 기록 자체는 남긴다.
- **전진했을 때만 발행한다.** 같은 값 재시도·뒤로 가는 요청까지 발행하면 수신 측이 같은 읽음을 두 번 반영한다. 같은 사람이라도 새 메시지를 읽어 커서가 앞으로 갈 때마다 다시 발행된다 — 읽음은 한 번 일어나는 사건이 아니라 계속 전진하는 상태다.
- **`previousLastReadMessageId`(처음 읽음이면 null)를 함께 준다.** 수신 측은 `previous < id <= last` 구간에서 **읽은 사람(`memberId`)이 보내지 않은 모든 메시지**의 `unreadCount`를 1 줄인다 — 남이 보낸 메시지도, 내 읽음 이벤트도 포함한다. `unreadCount`가 조회자와 무관한 값이라 화면 주인이 누구든 같은 규칙이 적용된다. 내가 보낸 메시지만 줄이면 그룹에서 남의 메시지 숫자가 새로고침 전까지 그대로 남는다(2026-09-27 QA). 구간 없이 `id <= last` 전체를 줄이면 앞선 READ 로 이미 줄인 메시지가 다시 줄어든다(40까지 읽은 뒤 42까지 읽으면 1~40이 두 번 빠진다).
- 발행 빈도는 클라이언트가 `POST /read`를 부르는 빈도와 같다 — 메시지마다 부르면 그만큼 나가고, 화면에 보이는 마지막 메시지 기준으로 묶어 부르면 줄어든다.
- FE 배포 순서: FE 가 `type: "READ"` 분기를 갖기 전에는 READ 프레임이 메시지로 파싱된다. 이벤트 발행([#182](https://github.com/ditto-develop/ditto-server/issues/182))은 FE 분기와 함께 나가야 한다.

## 핵심 규칙·불변식
- 방 생성: `PersonalMatch` 수락(ACCEPT) 시, 그룹은 `GroupMatch` 활성화 시 같은 트랜잭션에서 생성, 멱등(이미 있으면 no-op).
- 페이징: `id` 커서(`id < cursor` DESC), OFFSET 금지. 응답 `nextCursor` = 반환된 가장 과거 메시지 id(페이지가 가득 찼을 때만, 아니면 null). 답장 원문으로 이동하는 `fromMessageId` 조회는 가득 차지 않아도 `nextCursor`를 줄 수 있다(아래 답장 항목).
- 답장 원문은 같은 방의 회원 메시지만 된다(`ChatMessage.canBeRepliedToIn`). `chat_message.id`가 방 구분 없는 전역 값이라 방을 따로 확인한다(읽음 커서와 같은 이유).
  - 원문은 복사해 두지 않고 조회할 때 읽는다. 메시지 수정·삭제가 없어 원문이 바뀌지 않고, 복사하면 암호화도 한 번 더 해야 한다. 페이지의 원문은 한 번에 모아 읽는다(원문이 페이지보다 과거여도 온다). 방 목록은 이미 방마다 조회해, 원문까지 읽으면 쿼리가 방마다 하나 더 늘어 싣지 않는다.
  - `fromMessageId` 조회는 가득 차지 않아도 원문보다 과거가 남아 있으면 `nextCursor`를 준다(결과가 비면 `cursor`보다 과거를 본다). 주지 않으면 원문으로 이동한 뒤 위로 스크롤이 끊긴다.
  - 거부(7013·0001) 확인: 앱 거부는 로그에서 `답장할 수 없는 메시지입니다`로 찾는다(코드는 남지 않는다). QA 콘솔에서 낸 거부는 로그에 남지 않고 콘솔 알림에 `(코드 7013)`으로 뜬다. `ditto_chat_messages_sent_total{outcome="rejected"}`는 둘 다 센다.
  - QA: 콘솔 방 화면이 답장에 `↪ #원문에 답장`을 붙이고, 컴포저의 "답장할 #"에 번호를 넣으면 더미가 답장한다(빠른 입력에는 붙지 않는다). 가운데 회색 줄(SYSTEM·첫 대화 힌트)의 번호나 없는 번호를 넣으면 7013 이 뜬다. 0001(질문 카드 답장)은 콘솔에서 재현되지 않는다.
- 읽음: 멤버별 `last_read_message_id` 단조 증가(뒤로 안 감).
  - `lastReadMessageId`는 **그 방의 메시지**여야 한다(아니면 `BAD_REQUEST`). `chat_message.id`는 방 구분 없는 전역 값이라 다른 방 id 가 오면 커서가 안 본 메시지를 건너뛰어 전진하고, 커서를 되돌리는 경로가 없어 복구할 수 없다.
  - 갱신은 **멤버 행을 잠그고** 한다. FE 는 메시지가 들어올 때마다 `POST /read`를 응답을 기다리지 않고 부르므로 같은 회원의 요청이 겹친다. 잠금 없이 읽으면 둘 다 옛 커서를 보고 늦게 커밋된 쪽이 덮어 커서가 뒤로 간다. 잠그는 건 내 행 하나라 다른 회원과는 경합하지 않지만, 그래서 `markAsRead` 트랜잭션은 짧아야 한다. 외부 호출은 READ 이벤트 발행처럼 커밋 뒤 컨트롤러에서 한다.
  - 메시지 조회 응답의 `myLastReadMessageId`는 조회한 시점의 내 커서다(읽은 적이 없으면 null). 앱은 방에 들어온 첫 조회의 값으로 "여기까지 읽었어요"를 긋는다. 그 메시지가 첫 페이지 밖이면 `cursor`와 `fromMessageId=myLastReadMessageId`로 그 자리까지 받는다(답장 원문 이동과 같은 조회).
- 방 안읽음 수(`ChatRoomResponse.unreadCount`, 내가 안 읽은 수) = 커서 뒤(`id > last_read`, 커서가 없으면 전부) 메시지에서 내가 보낸 것과 첫 대화 힌트를 뺀 수. 규칙은 `ChatMessageRepository.countUnread` 한 곳에 있다.
  - 내가 보낸 것을 빼는 이유: 보내자마자 화면을 벗어나면 커서가 내 메시지까지 가지 못해 안 읽음으로 남는다.
  - SYSTEM 은 `senderId`가 사건을 일으킨 회원이라 남이 일으킨 것만 센다.
- **메시지별 안읽음 수**(`ChatMessageResponse.unreadCount`, 카카오톡의 `1`) = 발신자를 뺀 **현재 참여자**(`left_at IS NULL`) 중 커서가 그 메시지 앞에 있는(`last_read < id` 또는 NULL) 수. 규칙은 `ChatMessage.unreadCountAmong` 한 곳에 있다.
  - 발신자를 빼는 이유: 발신자 커서는 본인 메시지를 가리키지 않을 수 있어 넣으면 항상 1이 남는다. 조회자가 아니라 발신자를 빼므로 **조회자와 무관한 값**이고, REST 응답과 STOMP 브로드캐스트가 같은 수를 낸다.
  - 이탈자를 빼는 이유: 나간 사람은 영영 읽지 않아 넣으면 숫자가 줄지 않는다.
  - 서버가 만든 메시지(SYSTEM·QUIZ_HINT)는 읽음 표시 대상이 아니라 항상 0.
  - 스키마 변경 없이 방 멤버 목록(≤ 그룹 정원)을 한 번 읽어 메모리에서 센다 — 메시지당 쿼리를 내지 않는다.
- 인가: 방 멤버만 조회·구독·전송 가능. STOMP 구독 인가는 `StompAuthChannelInterceptor`. WS 인증 배경: [ADR 0009](../adr/0009-websocket-stomp-auth.md).
- 전송 내용: trim 후 공백 불가, 최대 1000자. 컬럼은 암호문 길이 때문에 `VARCHAR(8200)`이다 — 질문 카드·힌트 JSON 은 문항·선택지·힌트 질문을 함께 실어 텍스트 상한보다 길 수 있다.
- **본문은 암호화해 저장한다**([ADR 0043](../adr/0043-chat-content-server-side-encryption.md)). DB 에는 `enc:v1:` 접두어 암호문이 남고, 접두어 없는 행은 도입 전 평문이라 그대로 읽는다. 본문으로 검색·정렬하는 쿼리는 만들 수 없다.
- **운영 콘솔은 더미가 들어 있던 방의 대화만 연다**(`AdminQaRoomService.findRoom`). 실회원끼리의 대화는 운영자도 보지 않는다.
- **방별 알림 끄기**(`PUT`/`DELETE /api/v1/chat/rooms/{roomId}/mute`, `chat_room_member.muted_at`): 켜고 끄는 상태라 멱등이고 끝난 방도 막지 않는다. 푸시만 막고 센터 적재는 둔다 — 규칙은 [notification](notification.md) "방별 알림 끄기".
- **방 목록은 방 상태(`status`)와 내 평가 상태(`reviewStatus`·`reviewId`)를 함께 준다.** 평가 목록(`/member-reviews`)이 미완료만 주므로 "이미 끝냄"과 "아직 안 열림"이 둘 다 "목록에 없음"으로 보였다. `NOT_APPLICABLE`(재매칭 — 평가를 열지 않는다) / `NOT_OPENED`(방이 안 끝났거나, 끝났지만 평가 생성이 아직 — 복구 배치가 곧 연다) / `NOT_STARTED`·`IN_PROGRESS`·`COMPLETED`. 방 목록이 평가를 읽는 것은 조회 조립일 뿐이고, 종료 경로(`ChatRoomEndService`)가 평가를 모르는 규칙은 그대로다.

## 실시간·스케일
- 전송: STOMP over WebSocket + 내장 SimpleBroker(인메모리, **단일 인스턴스 전제**). 백프레셔 하드닝(아웃바운드 큐 유한화, send/message 크기·시간 상한)으로 느린 소비자발 OOM 차단.
- 스케일아웃(2번째 레플리카) 시 SimpleBroker → 외부 STOMP relay(RabbitMQ 등). 인메모리 브로커는 레플리카를 못 넘는다(구독자·발행자가 서로 못 봄).
- 생존 메트릭: STOMP 전송은 HTTP 메트릭에 안 잡혀서 따로 낸다 — `ditto.chat.messages.sent{outcome=success|rejected|error}`(`ChatStompController`), 현재 세션 수 `ditto.websocket.sessions`·비정상 종료 `ditto.websocket.sessions.closed{reason}`·`ditto.stomp.frames{frame}`(`ChatWebSocketMetrics`). 아웃바운드 큐는 Boot가 내는 `executor_*{name="clientOutboundChannelExecutor"}`로 본다. Grafana 대시보드·알림은 코드 밖(Grafana Cloud)에 있다.
  - Prometheus 이름은 `_`로 바뀌고 카운터에 `_total`이 붙는다: `ditto_chat_messages_sent_total`, `ditto_websocket_sessions`, `ditto_websocket_sessions_closed_total`, `ditto_stomp_frames_total`. 운영에서 확인: `curl localhost:8080/actuator/prometheus | grep ditto_`(prod 프로필만 노출).
  - 전송 실패율: `sum(rate(ditto_chat_messages_sent_total{outcome="error"}[5m])) / sum(rate(ditto_chat_messages_sent_total[5m]))`. 응답시간 p95는 prod의 SLO 버킷(`application-prod.yml`)으로 `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[5m])))`.
  - 끊김 알림(`DittoChatTransportErrors`)은 건수 말고 비율로 건다. 10분간 `sessions_closed{reason=~"transport_error|limit_exceeded"}` ÷ `stomp_frames{frame="connect"}`가 80%를 넘고 10건 이상인 상태가 10분 가면 울린다. 앱 백그라운드·망 전환 때문에 평소에도 20~60%는 끊겨서 건수 기준(10분 10건)은 저녁마다 울렸다(2026-12-13 변경).

## 핵심 파일
- 도메인: `domain/.../chat/entity`(`ChatRoom`·`ChatRoomMember`·`ChatMessage`·`ChatPeriod`), `repository`(+`querydsl` 커서 페이징), `converter`(본문 암호화). 스키마: `domain/db/V20260715000000_채팅 테이블 추가.sql`, 생명주기 컬럼은 `V20260803223317_채팅 종료 생명주기 컬럼 추가.sql`, 답장 컬럼은 `V20261201111108_채팅 메시지 답장 대상 컬럼 추가.sql`, 언급 컬럼은 `V20270102185028_채팅 메시지 언급 컬럼 추가.sql`.
- API: `api/.../chat/controller`(REST 조회·종료·숨김), `service/ChatService`(방 생성·목록·메시지 페이징·읽음·전송·숨김), `service/ChatMentionResolver`(언급 검증), `service/ChatRoomEndService`(만료 마감·예약 개방·사용자 종료), `service/ChatRoomAccessChecker`(멤버십·종료 여부 판정), `scheduler/ChatRoomLifecycleScheduler`(개방·마감 + 평가 열기·누락 복구), `websocket`(`WebSocketConfig`·`StompAuthChannelInterceptor`·`ChatStompController`).
