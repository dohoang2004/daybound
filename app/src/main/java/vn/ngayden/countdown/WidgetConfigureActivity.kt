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
import java.time.Clock

class WidgetConfigureActivity:Screen() {
    private var widgetId=AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var store:EventStore
    private lateinit var preset:WidgetPreset
    private var config=WidgetConfig()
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
        val events=store.events().filter { Countdown.visible(it) }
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
        val layoutGroup=ReferenceUi.group(body)
        val layout=ReferenceUi.row(layoutGroup,tr("Bố cục"),config.style.label,icon="▦")
        val theme=ReferenceUi.row(layoutGroup,tr("Màu nền"),config.theme.label,icon="◐")
        lateinit var update:()->Unit
        // Per-widget glass options, shown only for the glass background.
        val glassOptions=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;tag="widget_glass_options" }
        val glassStyle=ReferenceUi.row(glassOptions,tr("Kiểu kính"),config.glassStyle.label)
        glassOptions.addView(View(this).apply { setBackgroundColor(ReferenceUi.SEPARATOR) },0,
            LinearLayout.LayoutParams(-1,ReferenceUi.dp(this,.5f).coerceAtLeast(1)).apply { marginStart=dp(ReferenceUi.CARD_PAD_H.toInt()) })
        ReferenceUi.slider(glassOptions,tr("Độ đậm"),config.glass,live=true) { level -> config=config.copy(glass=level);update() }
        val glassSheenRow=ReferenceUi.row(glassOptions,tr("Ánh phản chiếu"),config.glassSheen.label)
        layoutGroup.addView(glassOptions,LinearLayout.LayoutParams(-1,-2))
        val eventRows=mutableListOf<Pair<Long,ReferenceRow>>();var updating=false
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
        val expand=ReferenceUi.toggle(manualOptions,tr("Đổi sang danh sách khi kéo cao"),config.expandToList) { enabled ->
            if(!updating) {
                config=config.copy(expandToList=enabled)
                update()
            }
        }
        val chronological=ReferenceUi.toggle(manualOptions,tr("Sắp xếp theo ngày"),config.chronological) { enabled ->
            if(!updating) {
                config=config.copy(chronological=enabled)
                update()
            }
        }
        manualOptions.addView(View(this).apply { setBackgroundColor(ReferenceUi.SEPARATOR) },0,
            LinearLayout.LayoutParams(-1,ReferenceUi.dp(this,.5f).coerceAtLeast(1)).apply { marginStart=dp(ReferenceUi.CARD_PAD_H.toInt()) })
        layoutGroup.addView(manualOptions,LinearLayout.LayoutParams(-1,-2))
        ReferenceUi.toggle(layoutGroup,tr("Chạm để mở cài đặt widget"),config.tapToConfigure) { enabled ->
            config=config.copy(tapToConfigure=enabled)
        }
        ReferenceUi.section(body,tr("Giao diện widget"))
        val styleGroup=ReferenceUi.group(body)
        val numberFontRow=ReferenceUi.row(styleGroup,tr("Phông số"),config.numberFont.label,icon="#")
        val customColorRow=ReferenceUi.row(styleGroup,tr("Màu nền tự chọn"),String.format(java.util.Locale.ROOT,"#%06X",config.bgColor and 0xffffff))
        val opacitySlider=ReferenceUi.slider(styleGroup,tr("Độ đậm nền"),config.bgOpacity,live=true) { level ->
            config=config.copy(bgOpacity=level);update()
        }
        val borderRow=ReferenceUi.row(styleGroup,tr("Viền"),config.border.label)
        val progressRow=ReferenceUi.row(styleGroup,tr("Thanh tiến độ"),config.progressBar.label)
        eventsGroup=ReferenceUi.group(body)
        fun setRowVisible(view:View,show:Boolean) {
            val state=if(show) View.VISIBLE else View.GONE
            view.visibility=state
            (view.parent as? LinearLayout)?.let { p -> p.getChildAt(p.indexOfChild(view)-1)?.visibility=state }
        }
        update={
            val chosen=Countdown.widgetOrder(currentEvents(),config)
            image.setImageBitmap(WidgetRenderer.render(chosen,size.width,size.height,config,this))
            val plan=WidgetRenderer.plan(chosen,size.width,size.height,config,this)
            count.text=tr("%s · %s/%s sự kiện",plan.style.label,plan.count,chosen.size)
            layout.text=tr("Bố cục\n%s",config.style.label);theme.text=tr("Màu nền\n%s",config.theme.label)
            glassStyle.text=tr("Kiểu kính\n%s",config.glassStyle.label)
            glassSheenRow.text=tr("Ánh phản chiếu\n%s",config.glassSheen.label)
            val isGlass=config.theme==WidgetTheme.GLASS || config.theme==WidgetTheme.GLASS_LIGHT
            glassOptions.visibility=if(isGlass) View.VISIBLE else View.GONE
            numberFontRow.text=tr("Phông số\n%s",config.numberFont.label)
            borderRow.text=tr("Viền\n%s",config.border.label)
            progressRow.text=tr("Thanh tiến độ\n%s",config.progressBar.label)
            val isCustom=config.theme==WidgetTheme.CUSTOM
            setRowVisible(customColorRow,isCustom)
            if(isCustom) {
                customColorRow.text=tr("Màu nền tự chọn\n%s",String.format(java.util.Locale.ROOT,"#%06X",config.bgColor and 0xffffff))
                customColorRow.leadingPreview=ReferenceUi.shape(this,config.bgColor,10f)
            }
            val hasOpacity=config.theme in setOf(WidgetTheme.DARK,WidgetTheme.LIGHT,WidgetTheme.GRAY,WidgetTheme.CUSTOM)
            setRowVisible(opacitySlider,hasOpacity)
            // Glass or translucent fills only read against a picture: a stand-in wallpaper lets the level show in the preview.
            val translucent=isGlass || (hasOpacity && config.bgOpacity<100)
            previewHost.background=if(translucent) android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(64,98,170),Color.rgb(150,84,140),Color.rgb(226,148,96))).apply { cornerRadius=dp(22).toFloat() } else null
            updating=true
            val automatic=config.style==WidgetStyle.AUTO
            val manualVisibility=if(automatic) View.GONE else View.VISIBLE
            manualOptions.visibility=manualVisibility
            expand.visibility=manualVisibility
            chronological.visibility=manualVisibility
            expand.isChecked=config.expandToList
            chronological.isChecked=config.chronological
            eventRows.forEach { (id,row) -> row.checked=id in selected }
            updating=false
            orderGroup.removeAllViews();orderGroup.visibility=if(!automatic && !all && !config.chronological && selected.size>1) View.VISIBLE else View.GONE
            if(orderGroup.visibility==View.VISIBLE) {
                ReferenceUi.section(orderGroup,tr("Thứ tự đã chọn"))
                val list=ReferenceUi.group(orderGroup)
                selected.toList().forEachIndexed { index,id ->
                    val event=events.firstOrNull { it.id==id }
                    if(event!=null) ReferenceUi.row(list,"${index+1}. ${event.title}",tr("Đổi thứ tự")) {
                        ReferenceUi.choices(this,"${index+1}. ${event.title}",listOf(tr("Đưa lên"),tr("Đưa xuống"),tr("Bỏ chọn"))) { action ->
                            when(action) { 0 -> reorder(id,-1);1 -> reorder(id,1);else -> selected.remove(id) };update()
                        }
                    }
                }
            }
        }
        layout.setOnClickListener { chooseLayout(hostSize(),currentEvents()) { choice ->
            config=choice
            update()
        } }
        theme.setOnClickListener {
            val sample=currentEvents().firstOrNull() ?: events.firstOrNull()
            ReferenceUi.choices(this,tr("Màu nền widget"),WidgetTheme.entries.map { it.label },config.theme.ordinal,
                preview={ index -> ReferenceUi.widgetThemePreview(this,WidgetTheme.entries[index],sample,config.glass,config.glassStyle,config.glassSheen,config.bgColor) }) { index ->
                config=config.copy(theme=WidgetTheme.entries[index]);update()
            }
        }
        glassStyle.setOnClickListener {
            val sample=currentEvents().firstOrNull() ?: events.firstOrNull()
            ReferenceUi.choices(this,tr("Kiểu kính"),GlassStyle.entries.map { it.label },config.glassStyle.ordinal,
                preview={ index -> ReferenceUi.widgetThemePreview(this,if(config.theme==WidgetTheme.GLASS_LIGHT) WidgetTheme.GLASS_LIGHT else WidgetTheme.GLASS,sample,config.glass,GlassStyle.entries[index],config.glassSheen) }) { index ->
                config=config.copy(glassStyle=GlassStyle.entries[index]);update()
            }
        }
        glassSheenRow.setOnClickListener {
            ReferenceUi.choices(this,tr("Ánh phản chiếu"),GlassSheen.entries.map { it.label },config.glassSheen.ordinal,
                preview={ index -> ReferenceUi.glassSheenPreview(this,GlassSheen.entries[index]) }) { index ->
                config=config.copy(glassSheen=GlassSheen.entries[index]);update()
            }
        }
        numberFontRow.setOnClickListener {
            ReferenceUi.choices(this,tr("Phông số"),NumberFont.entries.map { it.label },config.numberFont.ordinal,
                preview={ index -> ReferenceUi.numberFontPreview(this,NumberFont.entries[index]) }) { index ->
                config=config.copy(numberFont=NumberFont.entries[index]);update()
            }
        }
        borderRow.setOnClickListener {
            ReferenceUi.choices(this,tr("Viền"),WidgetBorder.entries.map { it.label },config.border.ordinal,
                preview={ index -> ReferenceUi.widgetBorderPreview(this,WidgetBorder.entries[index]) }) { index ->
                config=config.copy(border=WidgetBorder.entries[index]);update()
            }
        }
        progressRow.setOnClickListener {
            ReferenceUi.choices(this,tr("Thanh tiến độ"),ProgressStyle.entries.map { it.label },config.progressBar.ordinal,
                preview={ index -> ReferenceUi.progressStylePreview(this,ProgressStyle.entries[index]) }) { index ->
                config=config.copy(progressBar=ProgressStyle.entries[index]);update()
            }
        }
        customColorRow.setOnClickListener {
            ColorPicker.show(this,tr("Màu nền tự chọn"),config.bgColor) { color ->
                config=config.copy(bgColor=color);update()
            }
        }
        ReferenceUi.toggle(eventsGroup,tr("Tự lấy tất cả sự kiện"),all) { enabled ->
            all=enabled
            if(!enabled && selected.isEmpty() && events.isNotEmpty()) {
                val shown=WidgetRenderer.plan(Countdown.widgetOrder(events,config),size.width,size.height,config,this).slots.map { it.event.id }
                selected.addAll(shown.ifEmpty { listOf(events.first().id) })
            }
            setEventPickerVisible(!enabled,animate=true)
            update()
        }
        events.forEach { event ->
            val label="${event.iconText.takeIf { it.isNotBlank() }?.plus(" ") ?: ""}${event.title}"
            val row=ReferenceUi.row(eventPicker,label,eventPickerSubtitle(event)) {
                if(event.id in selected) selected.remove(event.id) else selected.add(event.id)
                update()
            }.apply {
                tag=event.id;showChevron=false;checked=event.id in selected
            }
            eventRows.add(event.id to row)
        }
        if(events.isNotEmpty()) {
            eventPicker.addView(View(this).apply { setBackgroundColor(ReferenceUi.SEPARATOR) },0,
                LinearLayout.LayoutParams(-1,ReferenceUi.dp(this,.5f).coerceAtLeast(1)).apply { marginStart=dp(ReferenceUi.CARD_PAD_H.toInt()) })
            eventsGroup.addView(eventPicker,LinearLayout.LayoutParams(-1,-2))
        }
        setEventPickerVisible(!all,animate=false)
        if(events.isEmpty()) ReferenceUi.row(eventsGroup,tr("Thêm sự kiện"),icon="+") { startActivity(Intent(this,EventEditorActivity::class.java)) }
        body.addView(orderGroup)
        ReferenceUi.help(body,tr("Tự động ưu tiên sự kiện sắp tới. Với bố cục chọn tay, bạn có thể tắt sắp xếp theo ngày để đổi thứ tự."))
        update();built=true
    }

    private fun chooseLayout(size:SizeF,events:List<Event>,onChoice:(WidgetConfig)->Unit) {
        var choice=config
        val dialog=ReferenceUi.sheet(this,tr("Bố cục widget")) { body,_ ->
            val preview=ImageView(this).apply {
                scaleType=ImageView.ScaleType.FIT_CENTER
                setPadding(dp(4),0,dp(4),0)
            }
            val ratio=size.height/size.width
            body.addView(preview,LinearLayout.LayoutParams(-1,dp((286*ratio).toInt().coerceIn(82,242))))
            val details=text("",ReferenceUi.TEXT_SUBTITLE,muted).apply { gravity=Gravity.CENTER;setPadding(0,dp(10),0,dp(22)) }
            body.addView(details)
            val controls=linkedMapOf<WidgetStyle,Button>()
            fun render() {
                val ordered=Countdown.widgetOrder(events,choice)
                val plan=WidgetRenderer.plan(ordered,size.width,size.height,choice,this)
                preview.setImageBitmap(WidgetRenderer.render(ordered,size.width,size.height,choice,this,maxPixels=220000))
                preview.contentDescription=tr("%s, %s sự kiện hiển thị",plan.style.label,plan.count)
                details.text=tr("%s · %s/%s sự kiện",plan.style.label,plan.count,events.size)
                controls.forEach { (style,button) ->
                    val selected=style==choice.style
                    button.isSelected=selected
                    button.text=if(selected) "✓ ${style.label}" else style.label
                    button.background=if(selected) ReferenceUi.accentGradientDrawable(this,12f) else shape(ReferenceUi.GROUP,12)
                    button.setTextColor(Color.WHITE)
                }
            }
            WidgetStyle.entries.chunked(2).forEach { styles ->
                val row=LinearLayout(this)
                styles.forEach { style ->
                    val button=Button(this).apply {
                        text=style.label
                        textSize=15f
                        isAllCaps=false
                        stateListAnimator=null
                        setOnClickListener {
                            choice=if(style==config.style) config else config.copy(style=style,expandToList=style==WidgetStyle.SINGLE)
                            render()
                        }
                    }
                    controls[style]=button
                    row.addView(button,LinearLayout.LayoutParams(0,dp(48),1f).apply {
                        marginStart=dp(4);marginEnd=dp(4);bottomMargin=dp(8)
                    })
                }
                body.addView(row)
            }
            render()
        }
        ReferenceUi.setDone(dialog,tr("Áp dụng")) { onChoice(choice);dialog.dismiss() }
    }
    private fun save() {
        if(!all && selected.isEmpty()) { ReferenceUi.showMessage(this,tr("Chưa có sự kiện"),tr("Chọn ít nhất một sự kiện hoặc bật tự lấy tất cả."));return }
        store.setConfig(widgetId,config.copy(ids=if(all) emptyList() else selected.toList()))
        WidgetEngine.update(this,widgetId,preset,tr("Đổi nội dung / bố cục"));WidgetEngine.schedule(this)
        setResult(RESULT_OK,Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId));finish()
    }
    override fun onSaveInstanceState(out:Bundle) { out.putString("config",EventCodec.widget(config.copy(ids=selected.toList())).toString());out.putBoolean("all",all);super.onSaveInstanceState(out) }
    companion object {
        internal fun eventPickerSubtitle(event:Event,clock:Clock=Clock.systemDefaultZone()):String {
            val date=Countdown.eventDate(event,clock)
            val c=Countdown.eventClock(event,clock)
            val occ=Countdown.occurrence(event,c)
            if(occ.past && event.after==AfterPolicy.ZERO) return "$date · ${tr("Đã đến hạn")}"
            val parts=Countdown.components(event,c,seconds=false).take(2)
            val tail=if(parts.isEmpty()) tr(event.todayMessage.ifBlank { "Hôm nay" }) else {
                val joined=parts.joinToString(" ") { "${it.value} ${it.label}" }
                if(occ.past) tr("%s đã qua",joined) else tr("còn %s",joined)
            }
            return "$date · $tail"
        }
    }
}
