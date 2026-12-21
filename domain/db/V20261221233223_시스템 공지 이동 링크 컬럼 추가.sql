-- 공지를 눌렀을 때 갈 곳(#426). 앱 경로나 https URL 이고, 링크 없이 보낸 공지는 NULL 이라 기존 행은 그대로다.
-- INSTANT 라 테이블을 다시 만들지 않는다. 배포 전에 먼저 실행한다(ddl-auto=validate).
ALTER TABLE system_notice
    ADD COLUMN deep_link VARCHAR(500) NULL COMMENT '눌렀을 때 이동할 앱 경로나 https URL (없으면 NULL)' AFTER body,
    ALGORITHM = INSTANT;
