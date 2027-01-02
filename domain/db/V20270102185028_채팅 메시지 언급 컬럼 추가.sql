-- 그룹 채팅 언급(#444): 메시지가 언급한 회원과 본문 위치. 언급이 없으면 NULL 이라 기존 행은 그대로다.
-- 값은 `회원ID:시작:끝` 을 콤마로 이은 문자열이다(ChatMentionsConverter). 이 값으로 찾지 않아 인덱스를 두지 않는다.
-- INSTANT 라 테이블을 다시 만들지 않는다. 배포 전에 먼저 실행한다(ddl-auto=validate).
ALTER TABLE chat_message
    ADD COLUMN mentions VARCHAR(1000) NULL COMMENT '언급한 회원과 본문 위치 (회원ID:시작:끝, 없으면 NULL)' AFTER content,
    ALGORITHM = INSTANT;
