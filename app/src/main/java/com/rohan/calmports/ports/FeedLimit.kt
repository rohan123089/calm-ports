package com.rohan.calmports.ports

/**
 * Feeds (YouTube, Instagram) never end, so the calm list stops after a few rows and says so.
 * You can ask for another batch; nothing loads on its own beyond the limit.
 */
object FeedLimit {
    const val STEP = 30

    /** First limit for [packageName], or null for apps that are not feeds (messaging has no limit). */
    fun initial(packageName: String): Int? = if (packageName in PortedApps.watchOnOpen) STEP else null

    fun <T> visible(items: List<T>, limit: Int?): List<T> = if (limit == null) items else items.take(limit)

    /** True when there is more to show than the limit allows (or more to load past it). */
    fun reached(itemCount: Int, limit: Int?, canLoadMore: Boolean): Boolean =
        limit != null && (itemCount > limit || (itemCount == limit && canLoadMore))
}
