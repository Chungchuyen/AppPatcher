package tn.loukious.facebookappadsremover.hooks

import java.util.concurrent.atomic.AtomicInteger

/**
 * Bản tối ưu dùng lâu dài v1.3.0 (nền v1.2.8): chỉ giữ số hook đã cài vì
 * FeedGuardHook dùng installedCount để quyết định đường lọc. Bộ đếm nóng
 * (invoked/batch/render), timer health 20s/90s và log chẩn đoán đã gỡ —
 * chúng chạy trên đường cuộn feed và chỉ phục vụ debug vòng trước.
 */
internal object FeedFilterDiagnostics {
    private val installedCounts =
        FeedPipeline.values().associateWith { AtomicInteger() }

    fun installed(pipeline: FeedPipeline) {
        installedCounts.getValue(pipeline).incrementAndGet()
    }

    fun installedCount(pipeline: FeedPipeline): Int =
        installedCounts.getValue(pipeline).get()

    fun invoked(pipeline: FeedPipeline) = Unit

    fun batch(pipeline: FeedPipeline, result: FeedFilterEngine.Partition) = Unit

    fun blocked(pipeline: FeedPipeline, decision: FeedFilterEngine.Decision) = Unit

    fun renderInspected(decision: FeedFilterEngine.Decision, aiEnabled: Boolean) = Unit

    fun renderInspected(
        pipeline: FeedPipeline,
        decision: FeedFilterEngine.Decision,
        aiEnabled: Boolean,
    ) = Unit

    fun scheduleHealth() = Unit

    fun logHealth(stage: String) = Unit
}
