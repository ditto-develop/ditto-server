package com.ditto.domain.quizcomment.repository

import com.ditto.domain.quizcomment.entity.QuizCommentSeen
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface QuizCommentSeenRepository : JpaRepository<QuizCommentSeen, Long> {

    fun findByMemberIdAndCommentIdIn(memberId: Long, commentIds: Collection<Long>): List<QuizCommentSeen>

    fun findByCommentIdIn(commentIds: Collection<Long>): List<QuizCommentSeen>

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from QuizCommentSeen s where s.memberId = :memberId")
    fun deleteAllByMemberId(@Param("memberId") memberId: Long): Int
}
