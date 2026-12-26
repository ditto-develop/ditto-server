package com.ditto.domain.quizcomment.entity

/** 댓글 공감 4종. 선언 순서가 화면 순서다. 값 추가만 허용한다. */
enum class QuizCommentReactionType(
    val emoji: String,
    val label: String,
) {
    ME_TOO("🙌", "나도요"),
    FUNNY("😂", "웃겨요"),
    TOUCHING("🥹", "뭉클해요"),
    CURIOUS("👀", "궁금해요"),
}
