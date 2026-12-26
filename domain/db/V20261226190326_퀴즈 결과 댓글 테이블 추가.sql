-- 퀴즈 결과 댓글(#432). 결과가 공개된 회차의 문항마다 댓글과 답글(1단계)을 단다.
-- 답글은 parent_comment_id 가 첫 댓글을 가리킨다. 지우면 status 를 DELETED 로 바꾸고 content 를 비운다.
CREATE TABLE quiz_comment
(
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '댓글 ID',
    quiz_set_id       BIGINT       NOT NULL COMMENT '퀴즈셋 ID',
    quiz_id           BIGINT       NOT NULL COMMENT '문항 ID',
    member_id         BIGINT       NOT NULL COMMENT '작성 회원 ID',
    parent_comment_id BIGINT       NULL COMMENT '답글이 달린 댓글 ID (댓글이면 NULL)',
    content           VARCHAR(200) NOT NULL COMMENT '내용 (지우면 빈 문자열)',
    request_id        VARCHAR(64)  NULL COMMENT '중복 등록을 막는 앱 요청 키',
    status            VARCHAR(20)  NOT NULL COMMENT '상태 (NORMAL, DELETED, HIDDEN)',
    created_at        DATETIME(6)  NOT NULL COMMENT '생성일시',
    updated_at        DATETIME(6)  NOT NULL COMMENT '수정일시',
    CONSTRAINT pk_quiz_comment PRIMARY KEY (id),
    CONSTRAINT quiz_comment_uk_1 UNIQUE (member_id, request_id)
);

CREATE INDEX quiz_comment_index_1 ON quiz_comment (quiz_set_id, quiz_id);
CREATE INDEX quiz_comment_index_2 ON quiz_comment (parent_comment_id);
CREATE INDEX quiz_comment_index_3 ON quiz_comment (member_id, created_at);

-- 댓글 공감. 한 사람이 한 댓글에 종류마다 한 번. 취소하면 행을 지운다.
CREATE TABLE quiz_comment_reaction
(
    id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '공감 ID',
    comment_id BIGINT      NOT NULL COMMENT '댓글 ID',
    member_id  BIGINT      NOT NULL COMMENT '누른 회원 ID',
    type       VARCHAR(20) NOT NULL COMMENT '공감 종류 (ME_TOO, FUNNY, TOUCHING, CURIOUS)',
    created_at DATETIME(6) NOT NULL COMMENT '생성일시',
    updated_at DATETIME(6) NOT NULL COMMENT '수정일시',
    CONSTRAINT pk_quiz_comment_reaction PRIMARY KEY (id),
    CONSTRAINT quiz_comment_reaction_uk_1 UNIQUE (comment_id, member_id, type)
);

-- 회원이 댓글 대화의 새 반응을 마지막으로 확인한 시각. 이 뒤에 온 답글·공감이 기록 탭의 새 반응이다.
CREATE TABLE quiz_comment_seen
(
    id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '확인 시각 ID',
    member_id  BIGINT      NOT NULL COMMENT '회원 ID',
    comment_id BIGINT      NOT NULL COMMENT '댓글 ID (답글이 아닌 첫 댓글)',
    seen_at    DATETIME(6) NOT NULL COMMENT '마지막 확인 시각',
    created_at DATETIME(6) NOT NULL COMMENT '생성일시',
    updated_at DATETIME(6) NOT NULL COMMENT '수정일시',
    CONSTRAINT pk_quiz_comment_seen PRIMARY KEY (id),
    CONSTRAINT quiz_comment_seen_uk_1 UNIQUE (member_id, comment_id)
);
