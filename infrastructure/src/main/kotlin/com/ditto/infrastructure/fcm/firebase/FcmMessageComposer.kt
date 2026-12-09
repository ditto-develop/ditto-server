package com.ditto.infrastructure.fcm.firebase

import com.ditto.infrastructure.fcm.PushMessage
import com.google.firebase.messaging.AndroidConfig
import com.google.firebase.messaging.AndroidNotification
import com.google.firebase.messaging.ApnsConfig
import com.google.firebase.messaging.Aps
import com.google.firebase.messaging.MulticastMessage
import com.google.firebase.messaging.Notification
import java.time.Instant

/**
 * [PushMessage]의 알림 속성을 FCM 메시지로 조립한다 — 어느 재료가 어느 플랫폼 블록에 놓이는지가
 * 여기 있다: `unreadCount`는 APNs 뱃지로, `ttl`은 Android `ttl`과 APNs `apns-expiration` 양쪽으로.
 *
 * Android 우선순위는 HIGH 고정 — 일반 우선순위는 Doze 모드에서 묶였다가 몰아서 배달돼
 * 채팅 알림이 늦는다. iOS 는 FCM 이 APNs 로 넘길 때 알아서 대응 우선순위를 쓴다.
 *
 * 소리·진동(ADR 0064): iOS 는 `sound: default` 가 있어야 소리가 나고, 무음 모드면 햅틱 설정에 따라 진동으로
 * 대신한다(iOS 에 진동만 켜는 필드는 없다). Android 8+ 는 소리·진동이 **채널**에 붙어서, 앱(ditto-fe
 * `PUSH_CHANNEL_ID`)이 만든 진동 켜진 채널로 보낸다. 채널이 아직 없는 기기는 FCM 이 기본 채널로 떨어뜨린다.
 */
internal object FcmMessageComposer {

    fun toMulticast(message: PushMessage, tokens: List<String>): MulticastMessage =
        MulticastMessage.builder()
            .addAllTokens(tokens)
            .setNotification(
                Notification.builder()
                    .setTitle(message.title)
                    .setBody(message.body)
                    .build(),
            )
            .putAllData(message.data)
            .setAndroidConfig(androidConfigOf(message))
            .setApnsConfig(apnsConfigOf(message))
            .build()

    private fun androidConfigOf(message: PushMessage): AndroidConfig =
        AndroidConfig.builder()
            .setPriority(AndroidConfig.Priority.HIGH)
            .setNotification(
                AndroidNotification.builder()
                    .setChannelId(ANDROID_CHANNEL_ID)
                    // 채널이 없는 Android 7.x(minSdk 24·25)용. 8+ 는 채널 설정을 따른다.
                    .setDefaultSound(true)
                    .setDefaultVibrateTimings(true)
                    .build(),
            )
            .apply { message.ttl?.let { setTtl(it.toMillis()) } }
            .build()

    private fun apnsConfigOf(message: PushMessage): ApnsConfig =
        ApnsConfig.builder()
            .setAps(
                Aps.builder()
                    .setSound(APNS_DEFAULT_SOUND)
                    .apply { message.unreadCount?.let { setBadge(it) } }
                    .build(),
            )
            .apply {
                // APNs 는 유효 기간을 절대 시각(epoch 초)으로 받는다.
                message.ttl?.let { putHeader(APNS_EXPIRATION_HEADER, Instant.now().plus(it).epochSecond.toString()) }
            }
            .build()

    private const val APNS_EXPIRATION_HEADER = "apns-expiration"

    /** APNs 예약값 — 시스템 기본 알림음. */
    private const val APNS_DEFAULT_SOUND = "default"

    /** ditto-fe `src/shared/lib/native/localNotifications.ts` 의 `PUSH_CHANNEL_ID` 와 같은 값이어야 한다. */
    private const val ANDROID_CHANNEL_ID = "ditto_default"
}
