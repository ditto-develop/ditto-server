package com.ditto.api.quizcomment.dto

import com.ditto.api.intronote.dto.IntroNotesResponse
import com.ditto.api.user.dto.PublicProfileResponse

/** 댓글 작성자 프로필. 매칭 후보에게 보이는 만큼만 연다(일치도는 없다). */
data class QuizCommentAuthorProfileResponse(
    val profile: PublicProfileResponse,
    val introNotes: IntroNotesResponse,
)
