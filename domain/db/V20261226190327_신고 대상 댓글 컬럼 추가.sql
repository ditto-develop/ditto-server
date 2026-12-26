-- 퀴즈 결과 댓글 신고(#432). 댓글 신고면 댓글 ID 와 신고 시점 원문을 남긴다. 회원 신고는 둘 다 NULL 이라 기존 행은 그대로다.
-- 작성자가 댓글을 지우면 댓글 행의 원문은 비우므로 어드민은 reported_content 로 본다.
-- 배포 전에 먼저 실행한다(ddl-auto=validate).
ALTER TABLE member_report
    ADD COLUMN quiz_comment_id  BIGINT       NULL COMMENT '신고한 퀴즈 결과 댓글 ID (댓글 신고가 아니면 NULL)',
    ADD COLUMN reported_content VARCHAR(200) NULL COMMENT '신고 시점의 댓글 원문 (댓글 신고가 아니면 NULL)',
    ALGORITHM = INSTANT;

CREATE INDEX member_report_index_4 ON member_report (quiz_comment_id);
