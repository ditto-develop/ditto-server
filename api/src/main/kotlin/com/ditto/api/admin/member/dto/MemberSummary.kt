package com.ditto.api.admin.member.dto

import com.ditto.api.admin.dummy.DummyMarker
import com.ditto.domain.member.entity.Gender
import com.ditto.domain.member.entity.Member
import com.ditto.domain.member.entity.MemberRole
import com.ditto.domain.member.entity.MemberStatus
import java.time.LocalDateTime

/** 회원 목록·검색 결과와 회원 화면 머리글. 이메일 같은 신원 정보는 싣지 않는다. */
class MemberSummary(
    val memberId: Long,
    val nickname: String,
    val status: MemberStatus,
    val role: MemberRole,
    val isDummy: Boolean,
    val gender: Gender?,
    val age: Int?,
    /** 가입을 마치지 않았으면 null. */
    val joinedAt: LocalDateTime?,
) {
    companion object {
        fun of(member: Member): MemberSummary =
            MemberSummary(
                memberId = member.id,
                nickname = member.nickname,
                status = member.status,
                role = member.role,
                isDummy = DummyMarker.isDummy(member.nickname),
                gender = member.gender,
                age = member.age,
                joinedAt = member.joinedAt,
            )
    }
}
