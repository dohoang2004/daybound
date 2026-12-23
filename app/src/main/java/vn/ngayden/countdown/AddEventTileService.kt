package vn.ngayden.countdown

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.time.Clock

class AddEventTileService : TileService() {
    companion object {
        fun launchIntent(context: Context): Intent =
            Intent(context, QuickAddActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }

        internal fun buildSubtitle(
            context: Context,
            events: List<Event>,
            clock: Clock = Clock.systemDefaultZone()
        ): String? {
            val visible = events.filter { Countdown.visible(it, clock) }
            val next = Countdown.sorted(visible, clock)
                .firstOrNull { !Countdown.occurrence(it, clock).past }
                ?: return null
            val occ = Countdown.occurrence(next, clock)
            val days = Countdown.daysUntil(occ.date, Countdown.eventClock(next, clock)).coerceAtLeast(0L)
            return if (days == 0L) {
                context.getString(R.string.tile_subtitle_today, next.title)
            } else {
                // Number first: the ColorOS tile cuts the subtitle at ~12 characters (Q-130).
                context.resources.getQuantityString(R.plurals.tile_subtitle_days, days.toInt(), next.title, days.toInt())
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = Tile.STATE_INACTIVE
            tile.label = getString(R.string.tile_add_day)
            if (Build.VERSION.SDK_INT >= 29) {
                tile.subtitle = buildSubtitle(this, EventStore(this).events())
            }
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val open = {
            val intent = launchIntent(this)
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(
                    this,
                    9301,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                startActivityLegacy(intent)
            }
        }
        if (isLocked) unlockAndRun(open) else open()
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun startActivityLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }
}
