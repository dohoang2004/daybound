package vn.ngayden.countdown

import android.app.Activity
import android.content.Context
import android.view.View

/**
 * Shared event context menu and delete/archive confirmation used by both [MainActivity] and [DayActivity].
 * Keeps menu order, wording, calendar sync, widget refresh and reminder rescheduling identical across screens.
 */
internal object EventActions {
    fun notifyChanged(context:Context,reason:String) {
        WidgetEngine.refreshSoon(context,reason)
        ReminderScheduler.reschedule(context)
    }

    fun archive(context:Context,store:EventStore,event:Event,archived:Boolean,onDone:()->Unit) {
        store.archive(event,archived)
        CalendarSync.syncSingleEvent(context,event.id)
        notifyChanged(context,if(archived) "Lưu trữ" else "Khôi phục")
        onDone()
    }

    fun delete(context:Context,store:EventStore,event:Event,onDone:()->Unit) {
        store.delete(event.id)
        CalendarSync.syncSingleEvent(context,event.id,deleted=true)
        notifyChanged(context,"Xóa")
        onDone()
    }

    fun confirmDelete(context:Context,store:EventStore,event:Event,archived:Boolean=event.archived,onGone:()->Unit) {
        ReferenceUi.confirm(
            context,
            tr("Xóa “%s”?",event.title),
            tr("Không thể hoàn tác việc xóa. Bạn có thể lưu trữ sự kiện để giữ lại dữ liệu."),
            tr("Xóa"),
            extraLabel=if(archived) null else tr("Lưu trữ thay thế"),
            onExtra=if(archived) null else ({ archive(context,store,event,true,onGone) })
        ) {
            delete(context,store,event,onGone)
        }
    }

    fun showMenu(
        activity:Activity,
        store:EventStore,
        anchor:View,
        event:Event,
        onTasks:()->Unit,
        onUpdated:()->Unit,
        onRemoved:()->Unit=onUpdated
    ) {
        ReferenceUi.press(anchor)
        ReferenceUi.hideKeyboard(activity)
        val items=mutableListOf<ReferenceUi.Action>()
        items.add(ReferenceUi.Action(tr("Việc cần làm"),ReferenceUi.TEXT) { onTasks() })
        if(!store.sortByName() && !Countdown.occurrence(event).past) {
            items.add(ReferenceUi.Action(tr(if(event.pinned) "Bỏ ghim" else "Ghim lên đầu"),ReferenceUi.TEXT) {
                store.pin(event.id,!event.pinned)
                onUpdated()
            })
        }
        if(event.location.isNotBlank()) {
            items.add(ReferenceUi.Action(tr("Mở bản đồ"),ReferenceUi.TEXT) { MapsLink.open(activity,event.location) })
        }
        items.add(ReferenceUi.Action(tr("Chia sẻ"),ReferenceUi.TEXT) { EventShare.show(activity,event) })
        if(event.archived) {
            items.add(ReferenceUi.Action(tr("Khôi phục"),ReferenceUi.TEXT) { archive(activity,store,event,false,onUpdated) })
        } else {
            items.add(ReferenceUi.Action(tr("Lưu trữ"),ReferenceUi.TEXT) { archive(activity,store,event,true,onRemoved) })
        }
        items.add(ReferenceUi.Action(tr("Xóa"),ReferenceUi.RED) { confirmDelete(activity,store,event,event.archived,onRemoved) })
        ReferenceUi.menu(activity,anchor,items)
    }
}
