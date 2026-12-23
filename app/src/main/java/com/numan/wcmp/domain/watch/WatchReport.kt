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
        STAYED_LOCKED,
        CHARGER_IN,
        CHARGER_OUT,
        SIM_IN,
        SIM_OUT,
        SWITCHED_OFF,
        SWITCHED_ON,
        /** An app was put on the phone. Not for updates. */
        INSTALLED,
        REMOVED;

        /** Something that someone did with the phone in their hand. */
        val isUse: Boolean get() = this == APP || this == STAYED_LOCKED || this == INSTALLED || this == REMOVED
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
    val installed: Int get() = moments.count { it.kind == WatchMoment.Kind.INSTALLED }
}

fun WatchWithMoments.toReport(): WatchReport {
    val sorted = moments.sortedBy { it.id }
    val told = sorted.filterIndexed { index, moment ->
        // Tapped and then unlocked is simply an app that was opened
        val next = sorted.getOrNull(index + 1)
        !(moment.kind == WatchMoment.Kind.STAYED_LOCKED.name &&
            next?.kind == WatchMoment.Kind.APP.name && next.packageName == moment.packageName)
    }.mapNotNull {
        WatchMoment(
            id = it.id,
            // Left out when a newer version of WCMP wrote it down
            kind = WatchMoment.Kind.entries.find { kind -> kind.name == it.kind } ?: return@mapNotNull null,
            packageName = it.packageName,
            appName = it.appName,
            time = it.startedAt,
            lasted = it.endedAt?.minus(it.startedAt)?.coerceAtLeast(0)
        )
    }
    // An unlock after which nobody did anything is the owner, who came back and opened WCMP
    val last = told.indexOfLast { it.kind == WatchMoment.Kind.UNLOCK }
    val isOwner = last >= 0 && told.drop(last + 1).none { it.kind.isUse }
    val withoutOwner = if (isOwner) told.filterIndexed { index, _ -> index != last } else told
    return WatchReport(watch.id, watch.startedAt, watch.endedAt, withoutOwner)
}
