-- 1월 실험 B: 1:1 방이 끝난 방식에 따라 평가 1번 문항을 바꾼다 (ADR 0070).
-- 모두 NULL 허용으로 더한다. 기존 행은 기존 문항으로 열리고 답한 평가라 NULL 이 맞고, 채우지 않는다.

-- end_type 은 플래그와 상관없이 1:1 평가마다 남긴다. question_version 은 실험을 켠 뒤 열린 1:1 평가에만 남는다.
ALTER TABLE member_review
    ADD COLUMN end_type         VARCHAR(20) NULL COMMENT '1:1 방이 끝난 방식, 작성자 기준 (EXPIRED, SELF_LEFT, PARTNER_LEFT, UNKNOWN). 그룹과 옛 평가는 NULL' AFTER available_at,
    ADD COLUMN question_version INT         NULL COMMENT '이 평가가 묻는 문항 버전 (2=종료 유형별 문항). 기존 문항이면 NULL' AFTER end_type;

-- 답에도 버전을 따로 남긴다. 실험 평가라도 옛 앱이 기존 문항으로 낸 답은 NULL 이라 실험 응답과 섞이지 않는다.
ALTER TABLE review_answer
    ADD COLUMN question_version  INT         NULL COMMENT '답한 문항 버전 (2=종료 유형별 문항). 기존 문항으로 낸 답이면 NULL' AFTER comment,
    ADD COLUMN exit_reason       VARCHAR(30) NULL COMMENT '직접 나간 이유 (NO_REPLY, NOT_COMPATIBLE, NO_TOPIC, CONTACT_EXCHANGED, OTHER). 묻지 않았으면 NULL' AFTER question_version,
    ADD COLUMN wants_to_continue TINYINT(1)  NULL COMMENT '대화를 더 이어가고 싶었는지. 묻지 않았으면 NULL' AFTER exit_reason;
