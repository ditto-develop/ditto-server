package com.ditto.api.quizcomment.service

import com.ditto.domain.quiz.entity.Quiz
import com.ditto.domain.quiz.entity.QuizChoice
import com.ditto.domain.quiz.entity.QuizSet

/** 내 댓글 한 칸에 붙이는 회차·문항·내가 고른 답. */
data class MyQuizCommentContext(
    val quizSet: QuizSet,
    val quiz: Quiz,
    val myChoice: QuizChoice?,
)
