package com.ditto.domain.chat.converter

import com.ditto.domain.chat.entity.ChatMention
import jakarta.persistence.AttributeConverter
import jakarta.persistence.Converter

/**
 * 메시지의 언급 목록을 단일 컬럼에 `회원ID:시작:끝` 을 콤마로 이어 저장한다. 예: `7:0:3,8:5:9`.
 * 언급이 없으면 NULL 이다. 본문 내용은 들어가지 않아 암호화하지 않는다.
 */
@Converter
class ChatMentionsConverter : AttributeConverter<List<ChatMention>, String> {

    override fun convertToDatabaseColumn(attribute: List<ChatMention>?): String? =
        attribute
            ?.takeIf { it.isNotEmpty() }
            ?.joinToString(MENTION_DELIMITER) { listOf(it.memberId, it.start, it.end).joinToString(FIELD_DELIMITER) }

    override fun convertToEntityAttribute(dbData: String?): List<ChatMention> =
        dbData
            ?.split(MENTION_DELIMITER)
            ?.filter { it.isNotBlank() }
            ?.map { mention ->
                val (memberId, start, end) = mention.split(FIELD_DELIMITER)
                ChatMention(memberId = memberId.toLong(), start = start.toInt(), end = end.toInt())
            }
            .orEmpty()

    companion object {
        private const val MENTION_DELIMITER = ","
        private const val FIELD_DELIMITER = ":"
    }
}
