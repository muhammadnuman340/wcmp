package com.numan.wcmp.domain.watch

import com.numan.wcmp.data.local.database.entity.WatchWithMoments

data class WatchMoment(
    val id: Long,
    val kind: Kind,
    val packageName: String?,
    val appName: String?,
    val time: Long,
    /** Null when it is not known how long it lasted. */
    val lasted: Long?
) {
    enum class Kind {
        UNLOCK,
        APP,

        /** A locked app was tapped, but it was never unlocked. */
        STAYED_LOCKED
    }
}

/** What happened on the phone while it was being watched. */
data class WatchReport(
    val id: Long,
    val startedAt: Long,
    /** Null while it is still running. */
    val endedAt: Long?,
    /** Oldest first. */
    val moments: List<WatchMoment>
) {
    val isRunning: Boolean get() = endedAt == null
    val unlocks: Int get() = moments.count { it.kind == WatchMoment.Kind.UNLOCK }
    val appsOpened: Int
        get() = moments.filter { it.kind == WatchMoment.Kind.APP }.distinctBy { it.packageName }.size
    val stayedLocked: Int get() = moments.count { it.kind == WatchMoment.Kind.STAYED_LOCKED }
}

fun WatchWithMoments.toReport(): WatchReport {
    val sorted = moments.sortedBy { it.id }
    val told = sorted.filterIndexed { index, moment ->
        // Tapped and then unlocked is simply an app that was opened
        val next = sorted.getOrNull(index + 1)
        !(moment.kind == WatchMoment.Kind.STAYED_LOCKED.name &&
            next?.kind == WatchMoment.Kind.APP.name && next.packageName == moment.packageName)
    }.map {
        WatchMoment(
            id = it.id,
            kind = WatchMoment.Kind.valueOf(it.kind),
            packageName = it.packageName,
            appName = it.appName,
            time = it.startedAt,
            lasted = it.endedAt?.minus(it.startedAt)?.coerceAtLeast(0)
        )
    }
    // An unlock with nothing after it is the owner, who came back and opened WCMP
    val withoutOwner = if (told.lastOrNull()?.kind == WatchMoment.Kind.UNLOCK) told.dropLast(1) else told
    return WatchReport(watch.id, watch.startedAt, watch.endedAt, withoutOwner)
}
