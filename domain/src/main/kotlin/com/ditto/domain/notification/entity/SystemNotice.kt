package com.ditto.domain.notification.entity

import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.BaseEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.net.URI
import org.hibernate.annotations.Comment

/**
 * 어드민이 보낸 시스템 공지 한 건. 수신자별 기록은 [Notification](SYSTEM_NOTICE, target_id = 이 id)이고,
 * 여기는 "언제 누가 무엇을 몇 명에게 보냈나"만 남긴다. notification 은 30일 뒤 지워지지만 이 행은 남는다.
 *
 * 발송 시작 시 대상 수와 함께 생기고, 끝나면 실제 적재된 수가 채워진다. [recipientCount]가 null 이면
 * 아직 발송 중이다. 발송 도중 서버가 멈추면 null 로 남는다 — 상태 컬럼은 두지 않는다.
 *
 * 문구 길이 제한은 [Notification]과 같다. 공지 문구가 그대로 알림 문구가 되기 때문이다.
 * 눌렀을 때 갈 곳은 공지마다 정해서 여기에 둔다. 앱 경로나 https URL 이고, 없으면 앱만 열린다.
 */
@Entity
@Table(name = "system_notice")
class SystemNotice private constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Comment("제목")
    @Column(nullable = false, length = Notification.TITLE_MAX_LENGTH)
    val title: String,

    @Comment("본문")
    @Column(length = Notification.BODY_MAX_LENGTH)
    val body: String?,

    @Comment("눌렀을 때 이동할 앱 경로나 https URL (없으면 NULL)")
    @Column(name = "deep_link", length = DEEP_LINK_MAX_LENGTH)
    val deepLink: String?,

    @Comment("발송한 어드민 회원 ID")
    @Column(name = "author_member_id", nullable = false)
    val authorMemberId: Long,

    @Comment("발송자 이름 (발송 시점 스냅샷)")
    @Column(name = "author_name", length = 50)
    val authorName: String?,

    @Comment("발송자 이메일 (발송 시점 스냅샷)")
    @Column(name = "author_email", length = 100)
    val authorEmail: String?,

    @Comment("발송 시작 시 대상(활성 회원) 수")
    @Column(name = "target_count", nullable = false)
    val targetCount: Int,
) : BaseEntity() {

    @Comment("적재된 알림 수 (발송 중이면 NULL)")
    @Column(name = "recipient_count")
    var recipientCount: Int? = null
        protected set

    val isSending: Boolean
        get() = recipientCount == null

    /** 발송이 끝난 뒤 실제로 적재된 수를 남긴다. */
    fun recordRecipientCount(count: Int) {
        recipientCount = count
    }

    companion object {
        const val DEEP_LINK_MAX_LENGTH = 500

        // //host 나 /\host 는 브라우저가 다른 사이트 주소로 읽는다.
        private val APP_PATH_PATTERN = Regex("""^/(?![/\\])\S*$""")

        // 앱 웹뷰 안에서 그대로 열리는 도메인(ditto-fe capacitor.config.ts 의 allowNavigation).
        // 외부 브라우저로 넘어가지 않고 앱 화면을 덮어 버려 공지 링크로 받지 않는다.
        private val IN_APP_NAVIGATION_HOSTS = listOf("ditto.pics", "kakao.com", "appleid.apple.com")
        private const val APP_SERVER_HOST = "ditto.pics"
        private val APP_HOSTS = setOf(APP_SERVER_HOST, "www.$APP_SERVER_HOST")

        /**
         * 문구는 앞뒤 공백을 지우고 줄바꿈을 LF 로 맞춘 뒤 검사한다. 브라우저 폼은 textarea 줄바꿈을 CRLF 로
         * 보내서, 화면의 maxlength 를 통과한 500자가 서버에서는 줄 수만큼 길어진다.
         */
        fun create(draft: SystemNoticeDraft, author: SystemNoticeAuthor, targetCount: Int): SystemNotice {
            val title = normalize(draft.title)
            val body = draft.body?.let(::normalize)?.takeIf { it.isNotEmpty() }
            val deepLink = normalizeDeepLink(draft.deepLink)
            validate(title, body, deepLink)
            return SystemNotice(
                title = title,
                body = body,
                deepLink = deepLink,
                authorMemberId = author.memberId,
                authorName = author.name,
                authorEmail = author.email,
                targetCount = targetCount,
            )
        }

        private fun normalize(text: String): String = text.replace("\r\n", "\n").trim()

        private fun normalizeDeepLink(link: String?): String? {
            val trimmed = link?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return withTrailingSlashIfAppPath(trimmed)
        }

        // FE 는 끝 슬래시 경로로 바로 들어간다. 없으면 리다이렉트가 한 번 낀다.
        private fun withTrailingSlashIfAppPath(link: String): String {
            if (!link.startsWith("/")) {
                return link
            }
            val pathEnd = link.indexOfAny(charArrayOf('?', '#')).takeIf { it >= 0 } ?: link.length
            val path = link.substring(0, pathEnd)
            if (path.endsWith("/")) {
                return link
            }
            return "$path/" + link.substring(pathEnd)
        }

        private fun validate(title: String, body: String?, deepLink: String?) {
            if (title.isEmpty()) {
                throw WarnException(ErrorCode.BAD_REQUEST, "제목을 입력하세요.")
            }
            if (title.length > Notification.TITLE_MAX_LENGTH) {
                throw WarnException(ErrorCode.BAD_REQUEST, "제목은 ${Notification.TITLE_MAX_LENGTH}자 이하여야 합니다.")
            }
            if (body != null && body.length > Notification.BODY_MAX_LENGTH) {
                throw WarnException(ErrorCode.BAD_REQUEST, "본문은 ${Notification.BODY_MAX_LENGTH}자 이하여야 합니다.")
            }
            deepLink?.let(::validateDeepLink)
        }

        private fun validateDeepLink(deepLink: String) {
            if (deepLink.length > DEEP_LINK_MAX_LENGTH) {
                throw WarnException(ErrorCode.BAD_REQUEST, "링크는 ${DEEP_LINK_MAX_LENGTH}자 이하여야 합니다.")
            }
            if (deepLink.startsWith("//") || deepLink.startsWith("/\\")) {
                throw WarnException(ErrorCode.BAD_REQUEST, "//나 /\\로 시작하는 링크는 쓸 수 없습니다. 외부 주소는 https://로 시작하게 넣으세요.")
            }
            if (APP_PATH_PATTERN.matches(deepLink)) {
                return
            }
            val host = httpsHostOf(deepLink)
                ?: throw WarnException(
                    ErrorCode.BAD_REQUEST,
                    "링크는 /로 시작하는 앱 경로나 https://로 시작하는 주소여야 합니다. 한글·특수문자가 든 주소는 브라우저 주소창에서 복사한 인코딩된 주소를 넣으세요.",
                )
            if (opensInsideApp(host)) {
                throw WarnException(ErrorCode.BAD_REQUEST, "$host 주소는 앱 안에서 열려 공지 링크로 쓸 수 없습니다.")
            }
        }

        private fun httpsHostOf(link: String): String? {
            val uri = runCatching { URI(link) }.getOrNull() ?: return null
            if (!uri.scheme.equals("https", ignoreCase = true)) {
                return null
            }
            // userinfo(https://ditto.pics@evil.example)와 끝 점(pf.kakao.com.)은 앱이 다른 호스트로 읽어 웹뷰 안에서 열 수 있다.
            if (uri.userInfo != null) {
                return null
            }
            return uri.host?.lowercase()?.takeIf { it.isNotBlank() && !it.endsWith(".") }
        }

        private fun opensInsideApp(host: String): Boolean {
            if (host in APP_HOSTS) {
                return false
            }
            // iOS Capacitor 는 서버 주소(https://ditto.pics)로 시작하는 주소를 앱 주소로 본다(ditto.picsart.com 등).
            if (host.startsWith(APP_SERVER_HOST)) {
                return true
            }
            return IN_APP_NAVIGATION_HOSTS.any { host == it || host.endsWith(".$it") }
        }
    }
}
