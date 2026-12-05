package com.ditto.domain.refreshtoken.repository.querydsl

import com.ditto.domain.refreshtoken.entity.RefreshToken
import java.time.LocalDateTime

interface RefreshTokenRepositoryCustom {
    fun deleteAllByMemberId(memberId: Long)

    fun deleteExpiredByMemberId(memberId: Long, now: LocalDateTime)

    fun deleteSupersededBy(usedToken: RefreshToken): Long
}
