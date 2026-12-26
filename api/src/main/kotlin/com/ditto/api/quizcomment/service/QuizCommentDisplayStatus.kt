package com.ditto.api.quizcomment.service

/** 보는 사람 기준의 댓글 상태. NORMAL 이 아니면 내용과 작성자를 내보내지 않고 화면은 자리 문구만 그린다. */
enum class QuizCommentDisplayStatus {
    NORMAL,

    /** "삭제된 댓글이에요". 작성자가 지웠거나 탈퇴했다. */
    DELETED,

    /** "운영 정책에 따라 가려진 댓글이에요". */
    HIDDEN,

    /** "볼 수 없는 댓글이에요". 나와 차단 관계인 사람이 썼다. */
    UNAVAILABLE,
}
