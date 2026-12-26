package com.ditto.domain.quizcomment.repository

import com.ditto.domain.quizcomment.entity.QuizComment
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

interface QuizCommentRepository : JpaRepository<QuizComment, Long> {

    fun findByQuizSetId(quizSetId: Long): List<QuizComment>

    /** 같은 댓글 신고를 한 줄로 세워 중복 검사와 자동 가림 개수가 동시 신고에도 맞게 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    fun findWithLockById(id: Long): QuizComment?

    fun findByQuizSetIdAndQuizId(quizSetId: Long, quizId: Long): List<QuizComment>

    fun findByParentCommentIdIn(parentCommentIds: Collection<Long>): List<QuizComment>

    fun findByMemberId(memberId: Long): List<QuizComment>

    fun existsByIdAndMemberId(id: Long, memberId: Long): Boolean

    fun existsByParentCommentIdAndMemberId(parentCommentId: Long, memberId: Long): Boolean

    fun findByMemberIdAndRequestId(memberId: Long, requestId: String): QuizComment?

    fun countByMemberIdAndCreatedAtGreaterThanEqual(memberId: Long, since: LocalDateTime): Long

    /** 답글이 달린 자리는 남기고 원문만 지운다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        """
        update QuizComment c
        set c.status = com.ditto.domain.quizcomment.entity.QuizCommentStatus.DELETED, c.content = ''
        where c.memberId = :memberId
        """,
    )
    fun eraseAllByMemberId(@Param("memberId") memberId: Long): Int
}
