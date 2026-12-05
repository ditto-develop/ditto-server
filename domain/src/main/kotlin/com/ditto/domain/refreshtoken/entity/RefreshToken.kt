package com.ditto.domain.refreshtoken.entity

import com.ditto.domain.BaseEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.Comment
import java.time.LocalDateTime

@Entity
@Table(
    name = "refresh_token",
    uniqueConstraints = [
        UniqueConstraint(columnNames = ["token"]),
    ],
    indexes = [
        Index(name = "refresh_token_index_1", columnList = "member_id"),
        Index(name = "refresh_token_index_2", columnList = "previous_token_id"),
    ],
)
class RefreshToken private constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Comment("회원 ID")
    @Column(name = "member_id", nullable = false)
    val memberId: Long,

    @Comment("리프레시 토큰 (UUID)")
    @Column(nullable = false, length = 36)
    val token: String,

    @Comment("회전 전 토큰 ID (로그인 발급이면 NULL)")
    @Column(name = "previous_token_id")
    val previousTokenId: Long? = null,

    expiresAt: LocalDateTime,
) : BaseEntity() {

    @Comment("만료 일시")
    @Column(name = "expires_at", nullable = false)
    var expiresAt: LocalDateTime = expiresAt
        protected set

    fun isExpired(now: LocalDateTime = LocalDateTime.now()): Boolean = expiresAt < now

    // 이 토큰은 새 토큰이 처음 쓰일 때까지 살아 있다. 회전 응답을 못 받은 기기가 다시 올 수 있어서다.
    fun rotate(token: String, expiresAt: LocalDateTime): RefreshToken = RefreshToken(
        memberId = memberId,
        token = token,
        previousTokenId = id,
        expiresAt = expiresAt,
    )

    /** 만료 시각을 [until]로 앞당긴다. 이미 그보다 이르면 그대로 둔다. */
    fun shortenExpiry(until: LocalDateTime) {
        expiresAt = minOf(expiresAt, until)
    }

    companion object {
        fun create(
            memberId: Long,
            token: String,
            expiresAt: LocalDateTime,
        ): RefreshToken = RefreshToken(
            memberId = memberId,
            token = token,
            expiresAt = expiresAt,
        )
    }
}
