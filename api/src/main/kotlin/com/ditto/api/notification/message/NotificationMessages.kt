package com.ditto.api.notification.message

import com.ditto.domain.chat.entity.ChatMessageType
import com.ditto.domain.notification.entity.NotificationType
import com.ditto.domain.sanction.entity.SanctionLevel
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * 알림 문구를 한곳에 모은다. 정본은 기획의 "알림 문구" 표고, 문구를 바꿀 때 여기만 고친다.
 *
 * **문구는 발송 시점에 확정해 저장한다**(`Notification` KDoc). 그래서 이 객체는 순수 함수 모음이고
 * 조회 경로에서는 쓰이지 않는다.
 */
object NotificationMessages {

    /** 이번 주 퀴즈가 열렸다. 표의 "12문항"은 셋마다 다를 수 있어 실제 문항 수([quizCount])로 채운다. */
    fun quizOpened(quizCount: Int): NotificationContent = NotificationContent(
        type = NotificationType.QUIZ_OPENED,
        title = "이번 주 퀴즈가 열렸어요",
        body = "수요일 자정까지 ${quizCount}문항에 답하면 매칭이 시작돼요.",
    )

    /** 이번 주 퀴즈 마감이 가깝다. */
    fun quizClosingSoon(): NotificationContent = NotificationContent(
        type = NotificationType.QUIZ_CLOSING_SOON,
        title = "오늘 자정에 퀴즈가 마감돼요",
        body = "답을 남기면 이번 주 매칭에 들어가요.",
    )

    /** 이번 주 매칭 후보가 생겼다. */
    fun matchResult(): NotificationContent = NotificationContent(
        type = NotificationType.MATCH_RESULT,
        title = "같은 답을 한 사람을 찾았어요",
        body = "누구인지 확인해보세요.",
    )

    /** 퀴즈를 끝냈지만 이번 주 후보가 없다. [secretRoundAt]이 있으면 그 라운드에 자동으로 들어간다고 안내한다. */
    fun noMatch(secretRoundAt: LocalDateTime?): NotificationContent {
        if (secretRoundAt == null) {
            return NotificationContent(
                type = NotificationType.NO_MATCH,
                title = "이번 주는 답이 닿지 않았어요",
                body = "다음 주에 새로운 질문으로 다시 찾아볼게요.",
            )
        }
        return NotificationContent(
            type = NotificationType.NO_MATCH,
            title = "이번엔 인연이 닿지 않았어요",
            body = "${roundTimeText(secretRoundAt)}에 한 번 더 찾아볼게요.",
        )
    }

    /** 시크릿 매칭 라운드에서 1:1 후보가 새로 생겼다. 신청·수락은 일요일 밤까지다. */
    fun secretMatchResult(): NotificationContent = NotificationContent(
        type = NotificationType.SECRET_MATCH_RESULT,
        title = "시크릿 매칭에서 인연을 찾았어요",
        body = "같은 답을 한 사람이 더 있어요. 일요일 밤까지 대화를 신청해보세요.",
    )

    /** 이번 주 퀴즈를 하나도 끝내지 않았다. 1:1 퀴즈를 풀면 [secretRoundAt] 라운드에 들어간다. */
    fun secretMatchReminder(secretRoundAt: LocalDateTime): NotificationContent = NotificationContent(
        type = NotificationType.SECRET_MATCH_REMINDER,
        title = "시크릿 매칭 기회가 있어요",
        body = "지금 1:1 퀴즈를 풀면 ${roundTimeText(secretRoundAt)}에 같은 답을 한 사람을 찾아드려요.",
    )

    /** 그룹이 인원을 채웠다. [memberCount]는 방에 모인 사람 수(나 포함)다. */
    fun groupFormed(memberCount: Int): NotificationContent = NotificationContent(
        type = NotificationType.GROUP_FORMED,
        title = "그룹이 만들어졌어요",
        body = "답이 비슷한 ${memberCount}명이 모였어요. 멤버를 확인해보세요.",
    )

    /**
     * 그룹이 인원을 채우지 못해 취소됐다. 수락한 사람(마감에 자동 참여한 사람 포함)에게만 간다.
     * [secretRoundAt]이 있으면 1:1 퀴즈를 풀어 그 라운드에 들어갈 수 있다고 안내한다.
     */
    fun groupNotFormed(secretRoundAt: LocalDateTime?): NotificationContent = NotificationContent(
        type = NotificationType.GROUP_NOT_FORMED,
        title = "이번 주는 인원 미달로 취소됐어요",
        body = secretRoundAt
            ?.let { "1:1 퀴즈를 풀면 ${roundTimeText(it)} 시크릿 매칭에 참여할 수 있어요." }
            ?: "다음 주에 새로운 질문으로 다시 찾아볼게요.",
    )

    /** [requesterNickname] 이 나와 1:1 재매칭을 원한다고 냈다. */
    fun rematchRequested(requesterNickname: String): NotificationContent = NotificationContent(
        type = NotificationType.REMATCH_REQUESTED,
        title = "${requesterNickname}님이 다시 만나고 싶어 해요",
        body = "수락하면 대화방이 열려요.",
    )

    /**
     * [counterpartNickname] 과의 재매칭이 성사되지 않았다. 기획 표에 없는 알림이라 문구는 확정 전이다.
     * 그룹에서 함께한 사이라 "거절했어요"보다 한 단계 부드럽게 둔다.
     */
    fun rematchRejected(counterpartNickname: String): NotificationContent = NotificationContent(
        type = NotificationType.REMATCH_REJECTED,
        title = "${counterpartNickname}님과의 재매칭이 이루어지지 않았어요",
        body = "다음 만남에서 새로운 인연을 만나보세요.",
    )

    /**
     * 재매칭이 성사돼 방이 생겼다. 월~수 성사면 방이 바로 열리고([opensNow]), 목~일 성사면 다음 월요일에 열린다(#401).
     */
    fun rematchMatched(counterpartNickname: String, opensNow: Boolean): NotificationContent = NotificationContent(
        type = NotificationType.REMATCH_MATCHED,
        title = "재매칭이 성사됐어요",
        body = if (opensNow) {
            "${counterpartNickname}님과 대화방이 다시 열렸어요. 수요일 자정까지예요."
        } else {
            "${counterpartNickname}님과의 대화방은 월요일에 열려요."
        },
    )

    /** [requesterNickname] 이 나에게 대화를 신청했다. 1:1 방은 수락하는 즉시 열린다(목요일 포함, #399). */
    fun matchRequested(requesterNickname: String): NotificationContent = NotificationContent(
        type = NotificationType.MATCH_REQUESTED,
        title = "${requesterNickname}님이 대화를 신청했어요",
        body = "수락하면 바로 대화방이 열려요.",
    )

    /** 내가 보낸 대화 신청을 [accepterNickname] 이 수락했다. 방은 이미 열렸다(#399). */
    fun matchAccepted(accepterNickname: String): NotificationContent = NotificationContent(
        type = NotificationType.MATCH_ACCEPTED,
        title = "${accepterNickname}님이 대화 신청을 수락했어요",
        body = "대화방이 열렸어요. 먼저 인사를 건네보세요!",
    )

    /**
     * 내가 보낸 대화 신청을 [rejecterNickname] 이 거절했다.
     *
     * 거절한 사람을 밝히는 이유: 한 주에 여러 명에게 신청할 수 있어 누구인지 없으면 알림이 쓸모없다.
     */
    fun matchRejected(rejecterNickname: String): NotificationContent = NotificationContent(
        type = NotificationType.MATCH_REJECTED,
        title = "${rejecterNickname}님이 대화 신청을 거절했어요",
        body = "새로운 인연에게 대화를 신청해보세요.",
    )

    /**
     * 채팅이 끝나 평가가 열렸다.
     *
     * 방 유형이 아니라 남은 상대 수로 문구를 고른다. 그룹이라도 상대가 1명만 남았으면 닉네임 문구가 맞다.
     */
    fun reviewRequest(counterpartNicknames: List<String>): NotificationContent = NotificationContent(
        type = NotificationType.REVIEW_REQUEST,
        title = "이번 만남은 어땠어요?",
        body = when (counterpartNicknames.size) {
            0 -> "지난 만남을 기록해주세요. 다음 매칭에 도움이 돼요."
            1 -> "${counterpartNicknames.first()}님과의 만남을 기록해주세요. 다음 매칭에 도움이 돼요."
            else -> "멤버들과의 만남을 기록해주세요. 다음 매칭에 도움이 돼요."
        },
    )

    /** 열린 평가를 아직 끝내지 않았다. */
    fun reviewReminder(): NotificationContent = NotificationContent(
        type = NotificationType.REVIEW_REMINDER,
        title = "이번 만남은 어떠셨나요?",
        body = "잠깐이면 돼요. 다음 만남을 위해 평가해주세요.",
    )

    /** 만남 투표가 시작됐다. 투표에는 마감 시각이 없어서(vote.md) 표의 {마감}은 방 종료 시각으로 채운다. */
    fun voteCreated(): NotificationContent = NotificationContent(
        type = NotificationType.VOTE_CREATED,
        title = "만남 투표가 시작됐어요",
        body = "언제 어디서 만날지 정해요. 일요일 자정까지 투표할 수 있어요.",
    )

    /** 만남 투표가 마감됐다. */
    fun voteClosed(): NotificationContent = NotificationContent(
        type = NotificationType.VOTE_CLOSED,
        title = "만남 투표가 끝났어요",
        body = "언제 어디서 만날지 확인해보세요.",
    )

    /** 채팅방이 열려 대화를 시작할 수 있다. 종료는 일요일 자정이다(`ChatPeriod`). */
    fun chatRoomOpened(): NotificationContent = NotificationContent(
        type = NotificationType.CHAT_ROOM_OPENED,
        title = "이제 대화를 시작할 수 있어요",
        body = "일요일 자정까지예요. 천천히 이야기 나눠보세요.",
    )

    /** 재매칭 방이 열렸다. 유형은 일반 방과 같고 문구만 다르다. 재매칭 방은 월~수에 열린다(#401). */
    fun rematchChatRoomOpened(counterpartNickname: String): NotificationContent = NotificationContent(
        type = NotificationType.CHAT_ROOM_OPENED,
        title = "${counterpartNickname}님과 대화를 다시 할 수 있어요",
        body = "수요일 자정까지예요. 대화를 이어서 나눠보세요.",
    )

    /** 재매칭 방이 열렸는데 상대 닉네임을 찾지 못했다. 일반 방 문구("일요일 자정까지")는 재매칭 종료 시각과 맞지 않아 따로 둔다. */
    fun rematchChatRoomOpenedWithoutNickname(): NotificationContent = NotificationContent(
        type = NotificationType.CHAT_ROOM_OPENED,
        title = "재매칭 대화를 다시 할 수 있어요",
        body = "수요일 자정까지예요. 대화를 이어서 나눠보세요.",
    )

    /**
     * 상대가 메시지를 보냈다. 본문은 미리보기다 — 이미지는 내용을 문구로 대신한다
     * (본문에 S3 key 가 그대로 들어가면 안 된다).
     */
    fun chatMessage(
        senderNickname: String,
        messageType: ChatMessageType,
        content: String,
    ): NotificationContent = NotificationContent(
        type = NotificationType.CHAT_MESSAGE,
        title = "${senderNickname}님의 메시지",
        body = when (messageType) {
            ChatMessageType.IMAGE -> "사진을 보냈어요."
            // 카드 본문은 JSON 이라 그대로 보이면 안 된다.
            ChatMessageType.QUIZ_CARD -> "질문을 보냈어요."
            else -> content
        },
    )

    /** 그룹 방에서 나를 언급했다. 유형은 새 메시지와 같아 방 알림 끄기·접기·이동할 화면도 같다. */
    fun chatMention(senderNickname: String, content: String): NotificationContent = NotificationContent(
        type = NotificationType.CHAT_MESSAGE,
        title = "${senderNickname}님이 나를 언급했어요",
        body = content,
    )

    /** 방이 열린 뒤 아무도 말하지 않았다. */
    fun chatNoMessage(): NotificationContent = NotificationContent(
        type = NotificationType.CHAT_NO_MESSAGE,
        title = "아직 대화가 시작되지 않았어요",
        body = "먼저 가벼운 인사부터 건네볼까요?",
    )

    /** 채팅 종료가 [hoursLeft]시간 남았다. */
    fun chatEndingSoon(hoursLeft: Long): NotificationContent = NotificationContent(
        type = NotificationType.CHAT_ENDING_SOON,
        title = "대화가 ${hoursLeft}시간 뒤에 닫혀요",
        body = "아직 못다 한 이야기가 있다면 지금 해보는 건 어때요?",
    )

    /** 운영 공지. 문구는 어드민이 입력한 그대로다(SystemNotice). */
    fun systemNotice(title: String, body: String?): NotificationContent = NotificationContent(
        type = NotificationType.SYSTEM_NOTICE,
        title = title,
        body = body,
    )

    /** 내가 한 신고가 제재로 처리됐다. 피신고자의 제재 수위·닉네임은 밝히지 않는다. */
    fun reportActioned(): NotificationContent = NotificationContent(
        type = NotificationType.REPORT_ACTIONED,
        title = "신고하신 내용을 처리했어요",
        body = "검토 결과 운영 정책에 따라 조치했어요. 알려주셔서 고마워요.",
    )

    /**
     * 신고로 제재를 받았다. 수위마다 막히는 것이 달라 본문이 갈린다.
     * 경고는 [startsAt](다음 주 월요일)부터 일주일 퀴즈 참여만, 정지는 [endsAt]까지 서비스 전체가 막힌다.
     */
    fun sanctionImposed(level: SanctionLevel, startsAt: LocalDateTime, endsAt: LocalDateTime?): NotificationContent =
        when (level) {
            SanctionLevel.WARNING -> NotificationContent(
                type = NotificationType.SANCTION_IMPOSED,
                title = "운영 정책 위반으로 경고를 받았어요",
                body = "${startsAt.format(DATE)}부터 일주일 동안 퀴즈에 참여할 수 없어요.",
            )
            SanctionLevel.SUSPENSION -> NotificationContent(
                type = NotificationType.SANCTION_IMPOSED,
                title = "운영 정책 위반으로 이용이 정지됐어요",
                body = "${requireNotNull(endsAt).format(DATE_TIME)}까지 서비스를 이용할 수 없어요.",
            )
            SanctionLevel.PERMANENT_BAN -> NotificationContent(
                type = NotificationType.SANCTION_IMPOSED,
                title = "운영 정책 위반으로 이용이 제한됐어요",
                body = "더 이상 서비스를 이용할 수 없어요.",
            )
        }

    /** 내 댓글이나 내가 답글을 단 댓글에 답글이 달렸다. 한 시간 안에 여러 명이 달면 [othersCount]명을 "외 N명"으로 묶는다. */
    fun quizCommentReply(replierNickname: String, othersCount: Int): NotificationContent = NotificationContent(
        type = NotificationType.QUIZ_COMMENT_REPLY,
        title = if (othersCount > 0) {
            "${replierNickname}님 외 ${othersCount}명이 답글을 남겼어요"
        } else {
            "${replierNickname}님이 답글을 남겼어요"
        },
        body = "같은 질문에서 이야기를 이어가 보세요.",
    )

    // 라운드 시각(SecretMatchingSchedule, 20:00)을 바꾸면 "저녁 8시"도 함께 고친다.
    private fun roundTimeText(secretRoundAt: LocalDateTime): String =
        "${secretRoundAt.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.KOREAN)} 저녁 8시"

    private val DATE = DateTimeFormatter.ofPattern("M월 d일")
    private val DATE_TIME = DateTimeFormatter.ofPattern("M월 d일 HH:mm")
}
