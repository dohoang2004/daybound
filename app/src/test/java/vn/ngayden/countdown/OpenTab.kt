package vn.ngayden.countdown

import android.app.Activity
import android.view.View
import android.view.ViewGroup

/** The page of the tab bar that is open. */
internal fun openTab(activity:Activity):ViewGroup {
    val pages=activity.window.decorView.findViewWithTag<ViewGroup>("tab_pages")
    return (0 until pages.childCount).map(pages::getChildAt).last { it.visibility==View.VISIBLE } as ViewGroup
}

/** Q-185: opens a row of the settings in place and gives what it holds; already open, it stays open. */
internal fun openFold(page:View,tag:String)=openFold(page.findViewWithTag<View>(tag))
internal fun openFold(row:View):ViewGroup {
    val group=row.parent as ViewGroup
    val fold=group.getChildAt(group.indexOfChild(row)+1) as Fold
    if(fold.part==0f) { row.performClick();org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600)) }
    return fold
}

/** Q-191: a picture or a chip inside a fold, by its name. */
internal fun choice(fold:View,name:String):View {
    fun all(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    return all(fold).single { it.contentDescription==name && (it.tag as? String)?.startsWith("choice_")==true }
}
