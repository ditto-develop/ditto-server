-- 답장(#403): 메시지가 인용한 같은 방 메시지. 답장이 아니면 NULL 이라 기존 행은 그대로다.
-- 원문은 PK 로 찾으므로 인덱스를 두지 않는다. INSTANT 라 테이블을 다시 만들지 않는다.
-- 배포 전에 먼저 실행한다(ddl-auto=validate).
ALTER TABLE chat_message
    ADD COLUMN parent_message_id BIGINT NULL COMMENT '답장 대상 메시지 ID (답장이 아니면 NULL)' AFTER message_type,
    ALGORITHM = INSTANT;
