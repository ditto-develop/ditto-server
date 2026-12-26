package com.ditto.domain.quizcomment.entity

enum class QuizCommentStatus {
    NORMAL,

    /** 작성자가 지웠거나 탈퇴했다. 원문은 지운다. */
    DELETED,

    /** 신고 누적이나 어드민 조치로 가렸다. 원문은 남겨 어드민이 숨김을 풀 수 있다. */
    HIDDEN,
}
