package com.ditto.domain.system.entity

/**
 * 어드민이 켜고 끄는 서버 기능. 행이 없으면 꺼진 것으로 본다 — 새 값을 추가해도 마이그레이션 없이 꺼진 채로 시작한다.
 *
 * 이름(`name`)이 DB 키라서 **바꾸면 그 플래그는 꺼진다.** 값을 없앨 때는 행도 함께 지운다 — 남은 행은 읽을 때
 * 건너뛰지만([FeatureFlagRepository.findAllByKeyIn]) 어드민 화면에도 안 보여 정리할 길이 없다.
 * 공개를 마쳐 지운 키와 그 응답은 `FeatureFlags.RETIRED_ALWAYS_ON` 에 남긴다.
 */
enum class FeatureFlagKey(val description: String) {
    // 값이 하나도 없으면 Hibernate 가 flag_key 를 빈 enum 타입으로 만들려다 테스트 스키마가 깨져서 둔다.
    UNUSED("쓰지 않는 자리 채움 값입니다. 켜고 꺼도 바뀌는 것이 없습니다."),
    CHAT_END_REVIEW(
        "1:1 대화방이 끝난 방식에 따라 평가 1번 문항을 바꾸고 평가 뒤 시크릿 매칭을 안내합니다(1월 실험). " +
            "켠 뒤에 열린 평가부터 적용되고, 꺼도 이미 열린 평가의 문항은 그대로입니다.",
    ),
    QUIZ_COMMENT("퀴즈 결과 댓글 화면을 모든 회원에게 보여 줍니다. 끄면 테스터 모드 기기에서만 보입니다. API 는 막지 않습니다."),
}
