-- 공개를 마쳐 enum 에서 지운 기능 플래그(SECRET_MATCHING)의 행을 지운다. 배경: docs/adr/0051 "폐기".
-- 정리용이다. 서버는 지금 enum 에 있는 키의 행만 읽어(findAllByKeyIn) 이 행이 남아 있어도 동작한다.
-- 배포가 안정돼 #415 이전 버전으로 롤백할 일이 없을 때 돌린다. 이전 버전은 이 행이 없으면 시크릿 매칭을 끈다.
-- 돌린 뒤 이전 버전으로 롤백했으면 어드민 기능 플래그 화면에서 SECRET_MATCHING 을 다시 켠다.
DELETE FROM feature_flag WHERE flag_key = 'SECRET_MATCHING';
