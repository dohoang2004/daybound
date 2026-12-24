package vn.ngayden.countdown

import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit

/** Robolectric takes this in place of [App]. Widgets, reminders and files work at once: its launcher shares its views with the test and allows one thread only. */
class TestApp:App() {
    override fun onCreate() { Lanes.widgets=AtOnce;Lanes.reminders=AtOnce;Lanes.files=AtOnce;V7PosterView.onGpu=false;Welcome.on=false;super.onCreate() }
    private object AtOnce:AbstractExecutorService() {
        override fun execute(task:Runnable)=task.run()
        override fun shutdown() {}
        override fun shutdownNow()=emptyList<Runnable>()
        override fun isShutdown()=false
        override fun isTerminated()=false
        override fun awaitTermination(time:Long,unit:TimeUnit)=true
    }
}
