package com.ditto.api.admin.support

import com.ditto.domain.member.entity.MemberStatus
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

class MemberStatusLabelTest : FreeSpec({
    val memberStatusLabel = MemberStatusLabel()

    "of 는 회원 상태를 운영자가 읽는 말로 바꾼다" {
        MemberStatus.entries.associateWith { memberStatusLabel.of(it) } shouldBe mapOf(
            MemberStatus.PENDING to "가입 미완료",
            MemberStatus.ACTIVE to "정상",
            MemberStatus.SUSPENDED to "이용 정지",
            MemberStatus.BANNED to "영구 차단",
            MemberStatus.LEFT to "탈퇴",
        )
    }

    "of 는 회원 행이 지워져 상태가 없으면 탈퇴로 보여 준다" {
        memberStatusLabel.of(null) shouldBe "탈퇴"
    }
})
