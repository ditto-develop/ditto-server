package com.ditto.api.admin.support

import com.ditto.domain.member.entity.MemberStatus
import org.springframework.stereotype.Component

/** 어드민 화면용 회원 상태 표기. Thymeleaf 에서 `${@memberStatusLabel.of(status)}` 로 호출. 회원 행이 지워져 null 이면 탈퇴다. */
@Component("memberStatusLabel")
class MemberStatusLabel {
    fun of(status: MemberStatus?): String = when (status) {
        MemberStatus.ACTIVE -> "정상"
        MemberStatus.PENDING -> "가입 미완료"
        MemberStatus.SUSPENDED -> "이용 정지"
        MemberStatus.BANNED -> "영구 차단"
        MemberStatus.LEFT, null -> "탈퇴"
    }
}
