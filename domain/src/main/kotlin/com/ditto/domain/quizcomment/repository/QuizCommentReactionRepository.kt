package com.ditto.domain.quizcomment.repository

import com.ditto.domain.quizcomment.entity.QuizCommentReaction
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface QuizCommentReactionRepository : JpaRepository<QuizCommentReaction, Long> {

    fun findByCommentIdIn(commentIds: Collection<Long>): List<QuizCommentReaction>

    fun findByMemberIdIn(memberIds: Collection<Long>): List<QuizCommentReaction>

    fun existsByCommentIdAndMemberIdAndType(commentId: Long, memberId: Long, type: QuizCommentReactionType): Boolean

    @Modifying
    @Query("delete from QuizCommentReaction r where r.commentId = :commentId and r.memberId = :memberId and r.type = :type")
    fun deleteOne(
        @Param("commentId") commentId: Long,
        @Param("memberId") memberId: Long,
        @Param("type") type: QuizCommentReactionType,
    ): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from QuizCommentReaction r where r.memberId = :memberId")
    fun deleteAllByMemberId(@Param("memberId") memberId: Long): Int
}
