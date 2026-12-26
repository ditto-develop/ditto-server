package com.ditto.api.quizcomment.service

/** cursor 는 앞 페이지 마지막 대화의 첫 댓글 ID 이고, 그보다 오래된 대화를 size 개 준다. */
class QuizCommentPage private constructor(
    private val cursor: Long?,
    private val size: Int,
) {
    fun slice(threads: List<QuizCommentThread>): QuizCommentPageSlice {
        val pageThreads = threads.filter { cursor == null || it.root.id < cursor }.take(size)
        val lastRootId = pageThreads.lastOrNull()?.root?.id ?: return QuizCommentPageSlice(pageThreads, nextCursor = null)
        val hasOlder = threads.any { it.root.id < lastRootId }
        return QuizCommentPageSlice(pageThreads, nextCursor = lastRootId.takeIf { hasOlder })
    }

    companion object {
        private const val DEFAULT_SIZE = 20
        private const val MAX_SIZE = 50

        fun of(cursor: Long?, size: Int?): QuizCommentPage = QuizCommentPage(cursor = cursor, size = coerceSize(size))

        /** 내 댓글 화면도 같은 크기 규칙을 쓴다. */
        fun coerceSize(size: Int?): Int = (size ?: DEFAULT_SIZE).coerceIn(1, MAX_SIZE)
    }
}

data class QuizCommentPageSlice(
    val threads: List<QuizCommentThread>,
    val nextCursor: Long?,
)
