-- refresh 회전(#407): 새 토큰에 회전 전 토큰을 남긴다. 로그인으로 발급한 토큰과 기존 행은 NULL 이다.
-- 새 토큰이 쓰이면 같은 회전 전 토큰에서 나온 형제 토큰을 지우므로 인덱스를 둔다.
-- 배포 전에 먼저 실행한다(ddl-auto=validate).
ALTER TABLE refresh_token
    ADD COLUMN previous_token_id BIGINT NULL COMMENT '회전 전 토큰 ID (로그인 발급이면 NULL)' AFTER token,
    ALGORITHM = INSTANT;

CREATE INDEX refresh_token_index_2 ON refresh_token (previous_token_id);
