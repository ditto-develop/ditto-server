-- 설정 > 알림의 답글 알림 스위치(#432). 기본 켜짐이라 기존 행은 모두 켜진 채로 시작한다.
-- 배포 전에 먼저 실행한다(ddl-auto=validate).
ALTER TABLE member_notification_setting
    ADD COLUMN comment_reply BOOLEAN NOT NULL DEFAULT TRUE COMMENT '퀴즈 결과 댓글 답글 알림 수신 여부' AFTER marketing,
    ALGORITHM = INSTANT;
