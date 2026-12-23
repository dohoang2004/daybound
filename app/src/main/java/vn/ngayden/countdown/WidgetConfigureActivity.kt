package vn.ngayden.countdown

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.SizeF
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject

class WidgetConfigureActivity:Screen() {
    private var widgetId=AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var store:EventStore
    private lateinit var preset:WidgetPreset
    private var config=WidgetConfig()
    private val forTasks get()=preset==WidgetPreset.TASKS
    private val selected=linkedSetOf<Long>()
    private var all=true
    private var eventSignature=""
    private var currentSize=SizeF(0f,0f)
    private var built=false
    private var pickerAnimator:ValueAnimator?=null

    override fun onCreate(state:Bundle?) {
        super.onCreate(state);setResult(RESULT_CANCELED)
        widgetId=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
        val info=AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)
        if(widgetId==AppWidgetManager.INVALID_APPWIDGET_ID || info?.provider?.packageName!=packageName) { finish();return }
        preset=WidgetPreset.entries.firstOrNull { it.provider.name==info.provider.className } ?: run { finish();return }
        store=EventStore(this)
        config=state?.getString("config")?.let { runCatching { EventCodec.widget(JSONObject(it)) }.getOrNull() } ?: store.config(widgetId)
        if(forTasks) config=config.copy(theme=TaskWidget.theme(config))
        selected.addAll(config.ids);all=state?.getBoolean("all") ?: config.ids.isEmpty()
        onBack { ReferenceUi.hideKeyboard(this);save() }
        build()
    }
    override fun onResume() {
        super.onResume()
        if(built && (store.events().toString()!=eventSignature || hostSize()!=currentSize)) build()
    }
    override fun onDestroy() { pickerAnimator?.cancel();super.onDestroy() }
    private fun hostSize():SizeF = WidgetEngine.currentSize(this,widgetId,preset)
    private fun build() {
        pickerAnimator?.cancel()
        val body=sheetPage(tr("Cài đặt widget"),{ finish() },{ save() },tr("Lưu widget"))
        body.setPadding(dp(20),dp(12),dp(20),dp(30))
        val events=(if(forTasks) listOf(store.inbox()) else emptyList())+store.events().filter { Countdown.visible(it) }
        eventSignature=store.events().toString();selected.retainAll(events.map { it.id }.toSet())
        val size=hostSize();currentSize=size
        val image=ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_CENTER;tag="widget_config_preview";contentDescription=tr("Xem trước widget %s",WidgetEngine.sizeLabel(size)) }
        val previewHost=object:FrameLayout(this) {
            override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
                val available=(MeasureSpec.getSize(widthMeasureSpec)-paddingLeft-paddingRight).coerceAtLeast(1)
                val height=(available*size.height/size.width).toInt().coerceAtMost(dp(280)).coerceAtLeast(1)
                val width=(height*size.width/size.height).toInt().coerceAtMost(available)
                val lp=image.layoutParams
                if(lp.width!=width || lp.height!=height) { lp.width=width;lp.height=height;image.requestLayout() }
                super.onMeasure(widthMeasureSpec,MeasureSpec.makeMeasureSpec(height+paddingTop+paddingBottom,MeasureSpec.EXACTLY))
            }
        }.apply { setPadding(dp(12),dp(8),dp(12),dp(8)) }
        previewHost.addView(image,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));body.addView(previewHost,LinearLayout.LayoutParams(-1,-2))
        val sizeText=text(WidgetEngine.sizeLabel(size),ReferenceUi.TEXT_SUBTITLE,muted).apply { gravity=Gravity.CENTER;tag="widget_config_size";setPadding(0,dp(8),0,dp(2)) };body.addView(sizeText)
        val count=text("",ReferenceUi.TEXT_SUBTITLE,muted).apply { gravity=Gravity.CENTER;setPadding(0,dp(2),0,dp(22)) };body.addView(count)
        fun group(top:Int=16)=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(top) }
        // The dividers of a block that shows and hides as one piece.
        fun lead(block:LinearLayout) = block.addView(View(this).apply { setBackgroundColor(ReferenceUi.LINE_DIVIDER) },0,LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(54) })
        val look=group(0)
        val layout=ReferenceUi.lineRow(look,tr("Bố cục"),icon=R.drawable.ic_line_layout)
        val theme=ReferenceUi.lineRow(look,tr("Màu nền"),icon=R.drawable.ic_line_palette)
        val customColorRow=ReferenceUi.lineRow(look,tr("Màu nền tự chọn"),icon=R.drawable.ic_line_drop)
        fun progressTitle()=if(config.theme.scenic) tr("Nhật thực, mây, mưa") else tr("Thanh tiến độ")
        fun progressNames()=if(config.theme.scenic) listOf(tr("Đứng yên"),tr("Đổi dần tới ngày"),tr("Đổi dần, có vòng")) else ProgressStyle.entries.map { it.label }
        fun liquidStep()=LiquidGlass.STEPS.indexOfFirst { it.first==config.liquid }
        var lastLiquid=config.liquid.takeIf { it>0 } ?: LiquidGlass.DEFAULT_LEVEL
        val liquidSwitch=ReferenceUi.rowSwitch(this,config.liquid>0).apply { tag="widget_liquid_switch";contentDescription=tr("Kính lỏng") }
        val liquidRow=ReferenceUi.lineRow(look,tr("Kính lỏng"),icon=R.drawable.ic_line_glass).apply { tag="widget_liquid" }
        // Q-191: every choice opens under its own row, so the picture above answers it at once.
        val doors=Folds();val keys=HashMap<View,String>()
        lateinit var update:()->Unit
        // Per-widget glass options, shown only for the glass background.
        val glassOptions=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;tag="widget_glass_options" }
        val glassStyle=ReferenceUi.lineRow(glassOptions,tr("Kiểu kính"),icon=R.drawable.ic_line_glass);lead(glassOptions)
        ReferenceUi.slider(glassOptions,tr("Độ đậm"),config.glass,live=true) { level -> config=config.copy(glass=level);update() }
        val glassSheenRow=ReferenceUi.lineRow(glassOptions,tr("Ánh phản chiếu"),icon=R.drawable.ic_line_sun)
        look.addView(glassOptions,LinearLayout.LayoutParams(-1,-2))
        val eventRows=mutableListOf<Pair<Long,CheckBox>>();var updating=false
        val orderGroup=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        lateinit var eventsGroup:LinearLayout
        val eventPicker=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;tag="widget_event_picker" }
        fun currentEvents():List<Event> = if(all) events else selected.mapNotNull { id -> events.find { it.id==id } }
        fun setEventPickerVisible(show:Boolean,animate:Boolean) {
            pickerAnimator?.cancel()
            if(events.isEmpty()) { eventPicker.visibility=View.GONE;return }
            val ms=if(animate) ReferenceUi.duration() else 0L
            if(!show) {
                if(eventPicker.visibility==View.GONE) return
                if(ms==0L || eventPicker.height==0) {
                    eventPicker.visibility=View.GONE;eventPicker.alpha=1f
                    eventPicker.layoutParams=eventPicker.layoutParams.apply { height=LinearLayout.LayoutParams.WRAP_CONTENT }
                    return
                }
                pickerAnimator=ValueAnimator.ofInt(eventPicker.height,0).apply {
                    duration=ms;interpolator=ReferenceUi.EASE_OUT
                    addUpdateListener {
                        eventPicker.alpha=1f-it.animatedFraction
                        eventPicker.layoutParams=eventPicker.layoutParams.apply { height=it.animatedValue as Int }
                    }
                    addListener(object:AnimatorListenerAdapter() {
                        private var cancelled=false
                        override fun onAnimationCancel(animation:Animator) { cancelled=true }
                        override fun onAnimationEnd(animation:Animator) {
                            if(!cancelled) {
                                eventPicker.visibility=View.GONE;eventPicker.alpha=1f
                                eventPicker.layoutParams=eventPicker.layoutParams.apply { height=LinearLayout.LayoutParams.WRAP_CONTENT }
                            }
                        }
                    })
                }.also { it.start() }
            } else {
                if(ms==0L) {
                    eventPicker.visibility=View.VISIBLE;eventPicker.alpha=1f
                    eventPicker.layoutParams=eventPicker.layoutParams.apply { height=LinearLayout.LayoutParams.WRAP_CONTENT }
                    return
                }
                val parentW=(eventsGroup.width-eventsGroup.paddingLeft-eventsGroup.paddingRight).takeIf { it>0 }
                    ?: (resources.displayMetrics.widthPixels-dp(40)).coerceAtLeast(1)
                eventPicker.visibility=View.VISIBLE
                eventPicker.measure(View.MeasureSpec.makeMeasureSpec(parentW,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED)
                val targetH=eventPicker.measuredHeight
                if(targetH<=0) {
                    eventPicker.alpha=1f
                    eventPicker.layoutParams=eventPicker.layoutParams.apply { height=LinearLayout.LayoutParams.WRAP_CONTENT }
                    return
                }
                eventPicker.alpha=0f
                eventPicker.layoutParams=eventPicker.layoutParams.apply { height=0 }
                pickerAnimator=ValueAnimator.ofInt(0,targetH).apply {
                    duration=ms;interpolator=ReferenceUi.EASE_OUT
                    addUpdateListener {
                        eventPicker.alpha=it.animatedFraction
                        eventPicker.layoutParams=eventPicker.layoutParams.apply { height=it.animatedValue as Int }
                    }
                    addListener(object:AnimatorListenerAdapter() {
                        private var cancelled=false
                        override fun onAnimationCancel(animation:Animator) { cancelled=true }
                        override fun onAnimationEnd(animation:Animator) {
                            if(!cancelled) {
                                eventPicker.alpha=1f
                                eventPicker.layoutParams=eventPicker.layoutParams.apply { height=LinearLayout.LayoutParams.WRAP_CONTENT }
                            }
                        }
                    })
                }.also { it.start() }
            }
        }
        fun reorder(id:Long,delta:Int) {
            val ids=selected.toMutableList();val old=ids.indexOf(id);val next=(old+delta).coerceIn(0,ids.lastIndex)
            if(old>=0 && old!=next) { ids.removeAt(old);ids.add(next,id);selected.clear();selected.addAll(ids) }
        }
        val manualOptions=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;tag="widget_manual_options" }
        val expand=ReferenceUi.lineToggle(manualOptions,tr("Đổi sang danh sách khi kéo cao"),config.expandToList,R.drawable.ic_line_down) { enabled ->
            if(!updating) {
                config=config.copy(expandToList=enabled)
                update()
            }
        }
        val chronological=ReferenceUi.lineToggle(manualOptions,tr("Sắp xếp theo ngày"),config.chronological,R.drawable.ic_line_clock) { enabled ->
            if(!updating) {
                config=config.copy(chronological=enabled)
                update()
            }
        }
        lead(manualOptions)
        val opacitySlider=ReferenceUi.slider(look,tr("Độ đậm nền"),config.bgOpacity,live=true) { level ->
            config=config.copy(bgOpacity=level);update()
        }
        val numberFontRow=ReferenceUi.lineRow(look,tr("Phông số"),icon=R.drawable.ic_line_text)
        val borderRow=ReferenceUi.lineRow(look,tr("Viền"),icon=R.drawable.ic_line_wstyle)
        val progressRow=ReferenceUi.lineRow(look,tr("Thanh tiến độ"),icon=R.drawable.ic_line_sliders)
        look.addView(manualOptions,LinearLayout.LayoutParams(-1,-2))
        val manualNote=ReferenceUi.lineNote(body,tr("Tắt sắp xếp theo ngày để tự đổi thứ tự."))
        eventsGroup=group()
        fun setRowVisible(view:View,show:Boolean) {
            val state=if(show) View.VISIBLE else View.GONE
            view.visibility=state
            if(!show && doors.open.isNotEmpty() && keys[view]==doors.open) doors.show("",false)
            (view.parent as? LinearLayout)?.let { p -> p.getChildAt(p.indexOfChild(view)-1)?.visibility=state }
        }
        var previousOrder=emptyList<Long>()
        update={
            val chosen=Countdown.widgetOrder(currentEvents(),config)
            val snapshot=config
            ArtworkQueue.preview(image) { if(forTasks) TaskWidget.render(chosen,size.width,size.height,snapshot,this) else WidgetRenderer.render(WidgetEngine.withTasks(chosen,snapshot),size.width,size.height,snapshot,this) }
            val plan=WidgetRenderer.plan(chosen,size.width,size.height,config,this)
            count.text=if(forTasks) tr("%s việc",StudyPlan.all(chosen).size) else tr("%s · %s/%s sự kiện",plan.label,plan.count,chosen.size)
            layout.value=config.style.label;theme.value=config.theme.label
            glassStyle.value=config.glassStyle.label;glassSheenRow.value=config.glassSheen.label
            val isGlass=config.theme==WidgetTheme.GLASS || config.theme==WidgetTheme.GLASS_LIGHT
            glassOptions.visibility=if(isGlass) View.VISIBLE else View.GONE
            if(!isGlass && doors.open.startsWith("glass")) doors.show("",false)
            numberFontRow.value=config.numberFont.label;borderRow.value=config.border.label
            // The landscapes have no bar: there the setting drives the sun, the clouds and the rain.
            progressRow.titleView.text=progressTitle();progressRow.value=progressNames()[config.progressBar.ordinal]
            // Poster themes draw fixed typography and edges. Keep stored classic options intact.
            setRowVisible(numberFontRow,!config.theme.poster)
            setRowVisible(borderRow,!config.theme.poster)
            liquidRow.value=LiquidGlass.STEPS.getOrNull(liquidStep())?.let { tr(it.second) }.orEmpty()
            setRowVisible(liquidRow,config.theme.poster)
            setRowVisible(progressRow,config.theme!=WidgetTheme.LEGACY && !forTasks)
            val isCustom=config.theme==WidgetTheme.CUSTOM
            setRowVisible(customColorRow,isCustom)
            customColorRow.value=String.format(java.util.Locale.ROOT,"#%06X",config.bgColor and 0xffffff)
            val hasOpacity=config.theme in setOf(WidgetTheme.DARK,WidgetTheme.LIGHT,WidgetTheme.GRAY,WidgetTheme.CUSTOM)
            setRowVisible(opacitySlider,hasOpacity)
            // Glass or translucent fills only read against a picture: a stand-in wallpaper lets the level show in the preview.
            val translucent=isGlass || config.theme.poster && config.liquid>0 || (hasOpacity && config.bgOpacity<100)
            previewHost.background=if(translucent) ReferenceUi.wallpaper(this,22f) else null
            updating=true
            liquidSwitch.isChecked=config.liquid>0
            val automatic=config.style==WidgetStyle.AUTO
            val manualVisibility=if(automatic || forTasks) View.GONE else View.VISIBLE
            manualOptions.visibility=manualVisibility;manualNote.visibility=manualVisibility
            expand.visibility=manualVisibility
            chronological.visibility=manualVisibility
            expand.isChecked=config.expandToList
            chronological.isChecked=config.chronological
            eventRows.forEach { (id,row) -> row.isChecked=id in selected }
            updating=false
            val order=if(!automatic && !forTasks && !all && !config.chronological && selected.size>1) selected.toList() else emptyList()
            orderGroup.visibility=if(order.isEmpty()) View.GONE else View.VISIBLE
            if(order.isNotEmpty() && previousOrder!=order) {
                previousOrder=order
                orderGroup.removeAllViews()
                ReferenceUi.lineSection(orderGroup,tr("Thứ tự đã chọn"))
                val list=ReferenceUi.lineGroup(orderGroup)
                selected.toList().forEachIndexed { index,id ->
                    val event=events.firstOrNull { it.id==id }
                    if(event!=null) ReferenceUi.lineRow(list,"${index+1}. ${event.title}",tr("Đổi thứ tự")) {
                        ReferenceUi.choices(this,"${index+1}. ${event.title}",listOf(tr("Đưa lên"),tr("Đưa xuống"),tr("Bỏ chọn"))) { action ->
                            when(action) { 0 -> reorder(id,-1);1 -> reorder(id,1);else -> selected.remove(id) };update()
                        }
                    }
                }
            }
        }
        fun sample()=(currentEvents()+events).firstOrNull { it.id!=Event.INBOX }
        /** [again]: the other choices whose pictures this one changes. */
        fun door(key:String,row:LineRow,names:()->List<String>,selected:()->Int,columns:Int,preview:((Int)->android.graphics.drawable.Drawable)?,again:String="",pick:(Int)->WidgetConfig) {
            keys[row]=key
            doors.add(key,row) { body -> ReferenceUi.tiles(body,names(),selected(),columns,preview) { index -> config=pick(index);if(again.isNotEmpty()) doors.again(again);update() } }
        }
        if(!forTasks) door("layout",layout,{ WidgetStyle.entries.map { it.label } },{ config.style.ordinal },2,null) { index ->
            val style=WidgetStyle.entries[index]
            if(style==config.style) config else config.copy(style=style,expandToList=style==WidgetStyle.SINGLE && size.height<216f)
        }
        val themes=pickableWidgetThemes(config.theme).filter { !forTasks || it.poster }
        door("theme",theme,{ themes.map { it.label } },{ themes.indexOf(config.theme) },3,
            { index -> ReferenceUi.widgetThemePreview(this,themes[index],sample(),config.glass,config.glassStyle,config.glassSheen,config.bgColor,side=58f) },"liquid") { index -> config.copy(theme=themes[index]) }
        door("glass_style",glassStyle,{ GlassStyle.entries.map { it.label } },{ config.glassStyle.ordinal },3,
            { index -> ReferenceUi.widgetThemePreview(this,if(config.theme==WidgetTheme.GLASS_LIGHT) WidgetTheme.GLASS_LIGHT else WidgetTheme.GLASS,sample(),config.glass,GlassStyle.entries[index],config.glassSheen,side=58f) }) { index ->
            config.copy(glassStyle=GlassStyle.entries[index]) }
        door("glass_sheen",glassSheenRow,{ GlassSheen.entries.map { it.label } },{ config.glassSheen.ordinal },3,
            { index -> ReferenceUi.glassSheenPreview(this,GlassSheen.entries[index]) }) { index -> config.copy(glassSheen=GlassSheen.entries[index]) }
        door("number",numberFontRow,{ NumberFont.entries.map { it.label } },{ config.numberFont.ordinal },3,
            { index -> ReferenceUi.numberFontPreview(this,NumberFont.entries[index]) }) { index -> config.copy(numberFont=NumberFont.entries[index]) }
        door("border",borderRow,{ WidgetBorder.entries.map { it.label } },{ config.border.ordinal },3,
            { index -> ReferenceUi.widgetBorderPreview(this,WidgetBorder.entries[index]) }) { index -> config.copy(border=WidgetBorder.entries[index]) }
        door("progress",progressRow,::progressNames,{ config.progressBar.ordinal },1,null) { index -> config.copy(progressBar=ProgressStyle.entries[index]) }
        door("liquid",liquidRow,{ LiquidGlass.STEPS.map { tr(it.second) } },::liquidStep,4,
            { index -> ReferenceUi.widgetThemePreview(this,config.theme,sample(),liquid=LiquidGlass.STEPS[index].first,side=58f) }) { index ->
            lastLiquid=LiquidGlass.STEPS[index].first;config.copy(liquid=lastLiquid) }
        // The switch turns the glass on and shows its steps; off, a tap anywhere on the row turns it on.
        liquidRow.addView(liquidSwitch,LinearLayout.LayoutParams(-2,-1).apply { marginStart=dp(10) })
        liquidRow.setOnClickListener { ReferenceUi.press(it);if(config.liquid==0) liquidSwitch.toggle() else doors.show(if(doors.open=="liquid") "" else "liquid",true) }
        liquidSwitch.setOnCheckedChangeListener { _,on ->
            if(!updating) { config=config.copy(liquid=if(on) lastLiquid else 0);update();if(on) doors.show("liquid",true) else if(doors.open=="liquid") doors.show("",true) }
        }
        customColorRow.setOnClickListener {
            ColorPicker.show(this,tr("Màu nền tự chọn"),config.bgColor) { color ->
                config=config.copy(bgColor=color);update()
            }
        }
        ReferenceUi.lineToggle(eventsGroup,tr("Tự lấy tất cả sự kiện"),all,R.drawable.ic_line_cal) { enabled ->
            all=enabled
            if(!enabled && selected.isEmpty() && events.isNotEmpty()) {
                val shown=if(forTasks) events.filter { it.checklist.isNotEmpty() }.map { it.id } else WidgetRenderer.plan(Countdown.widgetOrder(events,config),size.width,size.height,config,this).slots.map { it.event.id }
                selected.addAll(shown.ifEmpty { listOf(events.first().id) })
            }
            setEventPickerVisible(!enabled,animate=true)
            update()
        }
        events.forEach { event ->
            val box=ReferenceUi.pickRow(eventPicker,event,event.id in selected,detail=if(event.id==Event.INBOX) tr("Không gắn với sự kiện nào") else Countdown.metaLine(event.copy(checklist=emptyList()))) { on ->
                if(!updating) { if(on) selected.add(event.id) else selected.remove(event.id);update() }
            }
            box.tag=event.id;eventRows.add(event.id to box)
        }
        if(events.isNotEmpty()) {
            lead(eventPicker)
            eventsGroup.addView(eventPicker,LinearLayout.LayoutParams(-1,-2))
        }
        setEventPickerVisible(!all,animate=false)
        if(events.isEmpty()) ReferenceUi.lineRow(eventsGroup,tr("Thêm sự kiện"),icon=R.drawable.ic_line_plus) { startActivity(Intent(this,EventEditorActivity::class.java)) }
        body.addView(orderGroup)
        if(forTasks) { layout.visibility=View.GONE;look.getChildAt(look.indexOfChild(theme)-1).visibility=View.GONE } // one layout only, and the line under it
        else ReferenceUi.lineToggle(group(),tr("Chạm để mở cài đặt widget"),config.tapToConfigure,R.drawable.ic_line_widgets) { enabled ->
            config=config.copy(tapToConfigure=enabled)
        }
        update();built=true
    }

    private fun save() {
        if(!all && selected.isEmpty()) { ReferenceUi.showMessage(this,tr("Chưa có sự kiện"),tr("Chọn ít nhất một sự kiện hoặc bật tự lấy tất cả."));return }
        store.setConfig(widgetId,config.copy(ids=if(all) emptyList() else selected.toList()))
        val app=applicationContext;val id=widgetId;val shape=preset;val reason=tr("Đổi nội dung / bố cục")
        fun draw() { WidgetEngine.update(app,id,shape,reason);WidgetEngine.schedule(app) }
        // The launcher shows a new widget the moment this screen closes, so that one is drawn first.
        if(intent.action==AppWidgetManager.ACTION_APPWIDGET_CONFIGURE) draw() else WidgetEngine.paint { draw() }
        setResult(RESULT_OK,Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId));finish()
    }
    override fun onSaveInstanceState(out:Bundle) { out.putString("config",EventCodec.widget(config.copy(ids=selected.toList())).toString());out.putBoolean("all",all);super.onSaveInstanceState(out) }
}
