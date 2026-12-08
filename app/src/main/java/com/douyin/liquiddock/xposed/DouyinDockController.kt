package com.douyin.liquiddock.xposed

import android.app.Activity
import android.graphics.Color
import android.os.*
import android.view.*
import android.widget.*
import com.douyin.liquiddock.ui.*
import kotlin.math.*

internal const val TOP_BAR = "$HOST.homepage.tab.top.ui.titlebar.MainTitleBarContainer"
internal const val TOP_TAB = "$HOST.homepage.tab.top.ui.tabstrip.item.HomeTopTabItemViewNew"
internal const val TOP_CORNER = "$HOST.homepage.topcorner.ui.TopCornerEntranceView"
internal const val SPACE = "$HOST.feed.ui.bottom.BottomSpace"
internal const val VIDEO_HOLDER = "$HOST.ad.feed.VideoViewHolderRootView"
internal const val LIVE_HOLDER = "$HOST.feed.ui.LivePreviewFrameLayout"
internal const val LIVE_VIEW_LAYER = "com.bytedance.android.live.core.tetris.layer.core.ViewLayer"
internal const val OVERLAY = "$HOST.view.MeasureOnceCheckDrawChildRelativeLayout"
internal const val RIGHT_ACTIONS = "$HOST.feed.ui.FeedRightScaleView"
internal const val LEFT_INTRO = "$HOST.feed.ui.AwemeIntroInfoLayout"
internal const val PENETRATE_ROOT = "$HOST.feed.ui.PenetrateTouchRelativeLayout"
internal const val SEEKBAR = "$HOST.o.seekbar.DProSeekBar"
internal const val PHOTO_PROGRESS = "com.bytedance.ies.ugc.aweme.horizon.ui.progressbar.FeedListProgressBar"
internal const val MSG_LIST = "$HOST.im.sdk.module.session.rips.list.SessionListCheckDrawRV"
internal const val MSG_ROOT = "$HOST.im.sdk.module.session.rips.InterceptFrameLayout"

/** True only for the inner transparent interaction layer holding author caption + right 6 buttons, never the background layer. */
internal fun isLeafInteractionOverlay(v: View): Boolean {
    if (v.javaClass.name != OVERLAY || v !is ViewGroup) return false
    var hasRight = false
    for (i in 0 until v.childCount) {
        val c = v.getChildAt(i)
        val n = c.javaClass.name
        if (n == OVERLAY) return false
        if (n == RIGHT_ACTIONS) hasRight = true
    }
    return hasRight
}

/** One controller per resumed host. Never conceal the host controls until all five targets exist. */
internal class DouyinDockController(private val activity:Activity, private val hooks:XposedEntry):ViewTreeObserver.OnPreDrawListener {
 private val decor=activity.window.decorView
 internal val decorView: View get() = decor
 private val pageBadges=PageBadgeController(decor)
 fun observeBadgeTouch(e:MotionEvent)=pageBadges.touch(e)
 private var bar:ViewGroup?=null;private var dock:LiquidDockView?=null;private var targets=listOf<View>();private var publish:View?=null;private var tabHost:View?=null
 private val original=mutableMapOf<View,Float>();private var nextScan=0L;private var nextSync=0L;private var previous=-1;private var margin=-1;private var disposed=false
 private val labels=listOf("首页","朋友","消息","我");private val number=Regex("[0-9]+\\+?")
 fun start(){decor.viewTreeObserver.addOnPreDrawListener(this)}
 fun owns(v:Any?)=v===bar && dock?.parent!=null
 internal fun activeFor(v:View) = !disposed && dock?.isAttachedToWindow == true && v.rootView === decor
 private val overlays = java.util.WeakHashMap<View,Float>()
 private fun dockVisualTopOnScreen():Int {
     val v=dock ?: return 0
     if(disposed || !v.isAttachedToWindow || !v.isShown || v.alpha<=0f || bar?.isShown!=true || bar!!.alpha<=0f || v.height<=0)return 0
     val pos=IntArray(2);v.getLocationOnScreen(pos)
     return pos[1]+(v.height-v.barHeightPx)/2
 }
 fun overlayClearancePx():Int {
     val v=dock ?: return 0
     val top=dockVisualTopOnScreen();if(top<=0)return 0
     val d=v.resources.displayMetrics.density
     val parent=v.parent as? View ?: return 0
     val pPos=IntArray(2);parent.getLocationOnScreen(pPos)
     val parentBottom=pPos[1]+parent.height
     return (parentBottom-top+(18*d).roundToInt()).coerceAtLeast(0)
 }
 private fun updateOverlay(child:View, clearance:Int){
     if(clearance<=0 || child.height<=0)return
     var yInPage=child.top
     var p=child.parent as? View
     var pageHeight=0
     while(p!=null){
         if(p.javaClass.name==VIDEO_HOLDER || p.javaClass.name==LIVE_HOLDER){pageHeight=p.height;break}
         yInPage+=p.top+p.translationY.roundToInt()-p.scrollY
         p=p.parent as? View
     }
     if(pageHeight<=0)return
     val localBottom=yInPage+child.height
     val targetLocalBottom=(pageHeight-clearance).coerceAtLeast(0)
     val lift=(localBottom-targetLocalBottom).coerceAtLeast(0).toFloat()
     overlays.putIfAbsent(child,child.translationY)
     val targetY=-lift
     if(abs(child.translationY-targetY)>0.5f)child.translationY=targetY
 }
 private var offsets=mutableMapOf<View,Int>()
 private val spaces = java.util.WeakHashMap<View,Int>()
 private val seekbars = java.util.WeakHashMap<View,Float>()
 // DProSeekBar can fill the whole delegate frame. Inset its layout rather than translating its drawing.
 private val seekMargins = java.util.WeakHashMap<View,Int>()
 private fun setSeekMargin(child:View, margin:Int) {
     val lp=child.layoutParams as? FrameLayout.LayoutParams ?: return
     if(lp.bottomMargin!=margin){lp.bottomMargin=margin;child.layoutParams=lp}
 }
 private val photoBars = java.util.WeakHashMap<View,Float>()
 private val msgLists = java.util.WeakHashMap<ViewGroup,Pair<Boolean,Int>>()
 private val seekClipParents = mutableSetOf<ViewGroup>()
 private fun alignSeekbars() {
     val dockTop=dockVisualTopOnScreen()
     val gap=6f*decor.resources.displayMetrics.density
     val pos=IntArray(2)
     val needsClipOverride=mutableSetOf<ViewGroup>()
     for((child,originalY) in seekbars){
         val initialMargin=seekMargins[child]
         if(dockTop<=0 || !child.isAttachedToWindow || !child.isShown || child.height==0){
             if(initialMargin!=null)setSeekMargin(child,initialMargin)
             child.translationY=originalY
             continue
         }
         if(initialMargin!=null){
             val parent=child.parent as? FrameLayout ?: continue
             parent.getLocationOnScreen(pos)
             val dockTopInParent=dockTop-pos[1]
             val track=tree(child).firstOrNull { v ->
                 v!==child && v.isShown && v.width>=child.width/2 && v.height in 1..(child.height*3/4) &&
                     (v.javaClass.simpleName.contains("SeekBar") || v.javaClass.simpleName.contains("Progress"))
             }
             val innerBottomOffset=if(track!=null){
                 child.getLocationOnScreen(pos)
                 val childTop=pos[1]
                 track.getLocationOnScreen(pos)
                 // ProSeekBarView includes a touch target below its thin, centrally drawn rail.
                 val railBottom=if(track.javaClass.simpleName=="ProSeekBarView")track.height/2 else track.height
                 val trackBottomInChild=pos[1]-childTop+railBottom
                 (child.height-trackBottomInChild).coerceAtLeast(0)
             }else 0
             setSeekMargin(child,(parent.height-dockTopInParent-innerBottomOffset+gap.roundToInt()).coerceAtLeast(initialMargin))
             if(child.translationY!=0f)child.translationY=0f
             continue
         }
         child.getLocationOnScreen(pos)
         val rawBottom=pos[1]-child.translationY+child.height
         val lift=(rawBottom+originalY-(dockTop-gap)).coerceAtLeast(0f)
         if(abs(child.translationY-originalY+lift)>0.5f)child.translationY=originalY-lift
         if(lift<=0f || previous==2 || tabHost?.currentTab()==3)continue
         val top=rawBottom+originalY-lift-child.height
         var p=child.parent as? ViewGroup
         for(level in 1..2){
             val g=p ?: break
             if(g===decor || g.javaClass.name==MSG_ROOT || g.javaClass.name==MSG_LIST ||
                 generateSequence<Class<*>>(g.javaClass){it.superclass}.any{it.simpleName=="CoordinatorLayout"})break
             g.getLocationOnScreen(pos)
             if(top<pos[1] && (g.clipChildren || g in seekClipParents)){
                 needsClipOverride+=g
                 if(g.clipChildren)g.clipChildren=false
             }
             p=g.parent as? ViewGroup
         }
     }
     for(g in seekClipParents-needsClipOverride)g.clipChildren=true
     seekClipParents.clear();seekClipParents.addAll(needsClipOverride)
 }
 private val mallMargins = java.util.WeakHashMap<View,Int>()
 private var mallSource:View?=null
 private var boundMall:View?=null
 private var boundTop:View?=null
 private fun adjustMall(root:View) {
     val wrapper=(root.parent as? FrameLayout)?.parent as? ViewGroup ?: return
     if(wrapper.javaClass.name!="$HOST.feed.widget.FeedSwipeRefreshLayout")return
     val page=wrapper.parent as? FrameLayout ?: return
     val lp=wrapper.layoutParams as? ViewGroup.MarginLayoutParams ?: return
     val strip=bar?.height ?: return
     if(lp.height==-1 && lp.bottomMargin>0 && lp.bottomMargin in strip*3/4..strip && page.height-wrapper.bottom==lp.bottomMargin){
         mallMargins.putIfAbsent(wrapper,lp.bottomMargin);lp.bottomMargin=0;wrapper.layoutParams=lp
     }
     // Sample the settled Mall page itself (Regular & Lite), never the lingering Follow SurfaceView or negatively scrolled host pager.
     if((tabHost==null || tabHost?.currentTab()==0) && previous==0 && root.isShown){
         val r=android.graphics.Rect()
         if(root.getGlobalVisibleRect(r) && r.width()>=decor.width*7/8 && r.height()>decor.height/2)mallSource=root
     }
 }
 private fun syncMallSource(v:LiquidDockView,b:ViewGroup){
     if(boundMall===mallSource && (mallSource==null || boundTop===topBar))return
     val src=mallSource?:decor;val skip=setOfNotNull(v,b,topBar,topContainer)
     v.setBackdropSource(src,skip);topBar?.setBackdropSource(src,skip)
     v.invalidate();topBar?.invalidate()
     boundMall=mallSource;boundTop=topBar
 }
 private var lastPhotoLift = 0f
 private fun adjustHost(v:LiquidDockView?) {
     val clearance=overlayClearancePx()
     val d=v?.resources?.displayMetrics?.density ?: activity.resources.displayMetrics.density
     val videoSeekNodes=mutableSetOf<View>()
     val photoLift=if(clearance>0)clearance.toFloat() else 0f
     lastPhotoLift=photoLift
     val extras=mutableMapOf<View,Int>()
     val active=mutableMapOf<View,Int>()
     val photoNodes=mutableListOf<View>()
     fun page(v:View)=generateSequence(v){it.parent as? View}.firstOrNull{it.javaClass.name==VIDEO_HOLDER}
     fun content(v:View):Boolean {
         if(!v.isShown || v.alpha<=0 || v.width<=1 || v.height<1)return false
         if(v.javaClass.name==PHOTO_PROGRESS)return true
         return when(v){
             is TextView->v.text.isNotBlank()
             is ImageView->v.drawable!=null
             is ViewGroup->(0 until v.childCount).any{content(v.getChildAt(it))}
             else->!v.contentDescription.isNullOrBlank() || !v.willNotDraw() || v.background!=null
         }
     }
     mallSource=null
     for(child in tree(decor)) when(child.javaClass.name) {
         "com.bytedance.android.shopping.mallV3.widget.NoSlipFrameLayout" -> if(v!=null)adjustMall(child)
         SPACE -> {
             hooks.ensureBottomSpaceHook(child.javaClass)
             val lp=child.layoutParams ?: continue
             if(v!=null && lp.height!=0 && (lp.height in 1..300 || (lp.height<0 && child.height in 1..300))) {
                 spaces.putIfAbsent(child,lp.height);lp.height=0;child.layoutParams=lp // setter requests layout
             }
         }
         OVERLAY -> {
             if(isLeafInteractionOverlay(child)) {
                 active[child]=1
             }
         }
         LEFT_INTRO -> {
             val target=(child.parent as? View)?.takeIf{it.javaClass.name.endsWith("MeasureOnceCheckDrawChildFrameLayout")} ?: child
             active[target]=0
         }
         PENETRATE_ROOT -> if(child is ViewGroup && clearance>0){
             val holder=page(child)?:continue
             for(i in 0 until child.childCount){val sub=child.getChildAt(i)
                 if(sub.visibility==View.VISIBLE && sub.javaClass.simpleName.contains("LinearLayout") && sub.height in 2..220 && sub.bottom>=child.height-140 && content(sub)){
                     extras[holder]=max(extras[holder]?:0,sub.height);active[sub]=-1
                 }
             }
         }
         LIVE_VIEW_LAYER -> {
             if(child is ViewGroup && clearance>0) {
                 var p=child.parent as? View
                 var liveH=0
                 while(p!=null){if(p.javaClass.name==LIVE_HOLDER){liveH=p.height;break};p=p.parent as? View}
                 if(liveH>0) {
                     for(i in 0 until child.childCount) {
                         val sub=child.getChildAt(i)
                         if(sub.visibility!=View.VISIBLE || sub.height<=20 || sub.height>liveH/2) continue
                         if(sub.bottom>=liveH-300) updateOverlay(sub,clearance)
                     }
                 }
             }
         }
         SEEKBAR -> {
             if(v!=null)videoSeekNodes+=child
         }
         PHOTO_PROGRESS -> {
             if(v!=null && clearance>0) photoNodes+=child
         }
         MSG_LIST -> {
             if(v!=null && child is ViewGroup && clearance>0) {
                 msgLists.putIfAbsent(child, child.clipToPadding to child.paddingBottom)
                 if(child.clipToPadding) child.clipToPadding=false
                 val wantPad=max(child.paddingBottom, clearance)
                 if(child.paddingBottom!=wantPad) child.setPadding(child.paddingLeft,child.paddingTop,child.paddingRight,wantPad)
                 var p=child.parent as? ViewGroup
                 repeat(9){
                     val g=p ?: return@repeat
                     if(g.paddingBottom in 80..280) g.setPadding(g.paddingLeft,g.paddingTop,g.paddingRight,0)
                     val mlp=g.layoutParams as? ViewGroup.MarginLayoutParams
                     if(mlp!=null && mlp.bottomMargin in 80..280){mlp.bottomMargin=0;g.layoutParams=mlp}
                     val parentGroup=g.parent as? ViewGroup
                     if(parentGroup is LinearLayout && g.height>1000 && parentGroup.height-g.bottom in 80..280) {
                         val llp=g.layoutParams as? LinearLayout.LayoutParams
                         if(llp!=null && (llp.height>0 || llp.bottomMargin>0)){
                             llp.height=0;llp.weight=1f;llp.bottomMargin=0;g.layoutParams=llp
                         }
                     }
                     if(g.javaClass.name==MSG_ROOT) return@repeat
                     p=g.parent as? ViewGroup
                 }
             }
         }
         else -> if(clearance>0 && child.visibility==View.VISIBLE && child.height in 1..140 && child.width>=decor.width/2){
             val name=child.javaClass.simpleName
             if(name.endsWith("SeekBar") || name.endsWith("ProgressBar") || child is ProgressBar){
                 val holder=page(child) ?: continue
                 // Use layout coordinates so our previous lift cannot invalidate the bottom test.
                 var bottom=child.bottom
                 var p=child.parent as? View
                 while(p!=null && p!==holder){bottom+=p.top-p.scrollY;p=p.parent as? View}
                 if(bottom>=holder.height-140)videoSeekNodes+=child
             }
         }
     }
     for(pb in photoNodes){
         var p=pb.parent as? View
         var container:View?=null
         var alreadyLifted=false
         while(p!=null && p.javaClass.name!=VIDEO_HOLDER){
             if(p in active){alreadyLifted=true;break}
             val parent=p.parent as? View
             if(parent?.javaClass?.name==PENETRATE_ROOT && p.height in 2..220){container=p;break}
             p=parent
         }
         if(container!=null){
             page(container)?.let{h->extras[h]=max(extras[h]?:0,container.height)}
             active[container]=-1
             alreadyLifted=true
         }
         if(alreadyLifted){
             photoBars.remove(pb)?.let{pb.translationY=it}
         }else{
             active[pb]=-1
             var clipP=pb.parent as? ViewGroup
             repeat(4){val g=clipP?:return@repeat;if(g.javaClass.name==VIDEO_HOLDER)return@repeat;if(g.clipChildren)g.clipChildren=false;clipP=g.parent as? ViewGroup}
         }
     }
     for((view,kind) in active){
         val h=if(kind==0)extras[page(view)]?:0 else 0
         val extra=when{kind==1->(18*d).roundToInt(); h>0->h+(6*d).roundToInt(); else->0}
         active[view]=extra
         updateOverlay(view,clearance+extra)
     }
     for(old in offsets.keys-active.keys){overlays.remove(old)?.let{old.translationY=it}}
     val seekTargets=videoSeekNodes.filterTo(mutableSetOf()){ node ->
         generateSequence(node.parent as? View){it.parent as? View}.none{it in videoSeekNodes || it.javaClass.name==PHOTO_PROGRESS}
     }
     for(old in seekbars.keys-seekTargets){
         seekMargins.remove(old)?.let{setSeekMargin(old,it)}
         seekbars.remove(old)?.let{old.translationY=it}
     }
     for(node in seekTargets){
         seekbars.putIfAbsent(node,node.translationY)
         if(node.javaClass.name==SEEKBAR && node.parent is FrameLayout){
             (node.layoutParams as? FrameLayout.LayoutParams)?.let{seekMargins.putIfAbsent(node,it.bottomMargin)}
         }
     }
     offsets=active
 }
 private var topBar:LiquidTopBarView?=null
 private var topContainer:ViewGroup?=null
 private val hiddenTop=mutableMapOf<View,Float>()
 fun ownsTop(v:Any?)=v===topContainer && topBar?.isAttachedToWindow==true
 private fun removeTop(){
     hiddenTop.forEach{(v,a)->v.alpha=a};hiddenTop.clear();topBar?.let{(it.parent as? ViewGroup)?.removeView(it)};topBar=null;topContainer=null
     val v=dock;val b=bar;val host=v?.parent as? View;if(v!=null && b!=null && host!=null)v.setBackdropSource(decor,setOf(v,b))
 }
 private fun mirrorTop(){
     val b=topContainer?:return;val v=topBar?:return
     for(child in hiddenTop.keys.filter{it.parent!==b})hiddenTop.remove(child)?.let{child.alpha=it}
     for(i in 0 until b.childCount){val child=b.getChildAt(i);hiddenTop.putIfAbsent(child,child.alpha);if(child.alpha!=0f)child.alpha=0f}
     v.visibility=if(b.isShown)b.visibility else View.INVISIBLE;v.alpha=b.alpha;v.translationX=b.translationX;v.translationY=b.translationY;v.scaleX=b.scaleX;v.scaleY=b.scaleY
     val host=v.parent as? View?:return
     var y=(b.height-v.measuredHeight)/2;var child:View=b
     while(child!==host){val parent=child.parent as? View?:return;y+=child.top-parent.scrollY;if(child!==b)y+=child.translationY.roundToInt();child=parent}
     val lp=v.layoutParams as FrameLayout.LayoutParams;if(lp.topMargin!=y){lp.topMargin=y;v.layoutParams=lp}
 }
 private fun syncTop(dock:LiquidDockView,bar:ViewGroup){
     val b=tree(decor).firstOrNull{it.javaClass.name==TOP_BAR && it.isShown && it.width>0} as? ViewGroup
     if(b==null){if(topContainer?.isAttachedToWindow==false)removeTop();return}
     val host=generateSequence(b.parent as? View){it.parent as? View}.filterIsInstance<FrameLayout>().firstOrNull{it.height>decor.height/2}?:return
     if(topContainer!==b || topBar?.parent!==host){if(topContainer!=null)removeTop()}
     fun shown(v:View):Boolean=generateSequence(v){it.parent as? View}.takeWhile{it!==b}.all{it.visibility==View.VISIBLE && (hiddenTop[it]?:it.alpha)>0f}
     val items=tree(b).filter{it.javaClass.name==TOP_TAB && shown(it)}.sortedBy{it.left}.mapNotNull{tab->tree(tab).filterIsInstance<TextView>().firstOrNull{shown(it)&&it.text.isNotBlank()}?.let{tab to it}}.toList()
     if(items.isEmpty()){if(topContainer===b)removeTop();return}
     val corners=tree(b).filter{it.javaClass.name==TOP_CORNER && shown(it)}.sortedBy{it.screenX()}.toList()
     val left=corners.firstOrNull()?.takeIf{corners.size>1 || it.screenX()+it.width/2<b.screenX()+b.width/2};val right=corners.lastOrNull()?.takeUnless{it===left}
     val fresh=topBar==null
     val v=topBar?:LiquidTopBarView(activity).also{v->hooks.ensureTopBarHook(b.javaClass);host.addView(v,FrameLayout.LayoutParams(-1,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL));topBar=v;topContainer=b;val skip=setOf(v,b,dock,bar);v.setBackdropSource(decor,skip);dock.setBackdropSource(decor,skip)}
     fun marker(v:View,word:String):Boolean {
         if(v.javaClass.simpleName.contains(word,true))return true
         return v.id!=View.NO_ID && runCatching{v.resources.getResourceEntryName(v.id).contains(word,true)}.getOrDefault(false)
     }
     fun redDot(v:View):Boolean {
         if(!shown(v) || v.width<1 || v.height<1)return false
         if(marker(v,"badge") || marker(v,"dot") || v.contentDescription?.contains("\u7ea2\u70b9")==true)return true
         val color=when(val bg=v.background){is android.graphics.drawable.ColorDrawable->bg.color;is android.graphics.drawable.GradientDrawable->bg.color?.defaultColor;else->null}?:return false
         return max(v.width,v.height)<=16*v.resources.displayMetrics.density && Color.alpha(color)>100 && Color.red(color)>180 && Color.green(color)<120 && Color.blue(color)<150
     }
     v.setTabs(items.map{(tab,text)->TopTab(text.text.toString(),tree(tab).any(::redDot))})
     val click:(Int)->Unit={i->items.getOrNull(i)?.first?.performClick();nextSync=0};v.onTabSelect=click;v.onTabReselect=click;v.onMore=left?.let{{it.performClick();Unit}};v.onSearch=right?.let{{it.performClick();Unit}}
     val idx=items.indices.filter{i->tree(items[i].first).any{it.isSelected || it.isActivated}}.singleOrNull()
         ?:items.indices.filter{items[it].second.typeface?.isBold==true}.singleOrNull()
         ?:run{val scores=items.map{(_,t)->Color.luminance(t.currentTextColor)*Color.alpha(t.currentTextColor)*(hiddenTop[t]?:t.alpha)};scores.indices.filter{scores[it]==scores.maxOrNull()}.singleOrNull()}
         ?:tree(b).firstOrNull{shown(it) && it.width>0 && marker(it,"indicator")}?.let{indicator->
             val x=indicator.screenX()+indicator.width/2
             items.indices.minByOrNull{i->val tab=items[i].first;abs(tab.screenX()+tab.width/2-x)}
         }
     if(idx!=null)v.setSelectedIndex(idx,!fresh)
 }
 private fun resolve(b:ViewGroup):Boolean{
     val t=tree(b).filter{it.javaClass.name==TAB}.sortedBy{it.screenX()}.toList()
     if(t.any{it.width==0})return false
     val p=tree(b).firstOrNull{it.javaClass.name==PUB}
     when {
         t.size==4 && p!=null -> {targets=t;publish=p}
         t.size==5 && p==null -> {targets=listOf(t[0],t[1],t[3],t[4]);publish=t[2]}
         else -> return false
     }
     return true
 }
 private companion object {
     val reportedMount = java.util.concurrent.atomic.AtomicBoolean(false)
 }

 private fun reportMount(tabs: Int) {
     if (!reportedMount.compareAndSet(false, true)) return
     kotlin.concurrent.thread(isDaemon = true, name = "LiquidDock-status") {
         val version = runCatching { activity.packageManager.getPackageInfo(activity.packageName, 0).versionName }.getOrNull()
         val api = de.robv.android.xposed.XposedBridge.getXposedVersion()
         val sentProvider = runCatching {
             val extras = Bundle().apply { putInt("tabs", tabs); putInt("api", api) }
             activity.contentResolver.call(android.net.Uri.parse("content://com.douyin.liquiddock.status"), "report_active", version, extras) != null
         }.getOrDefault(false)
         if (!sentProvider) {
             runCatching {
                 val token = android.app.PendingIntent.getActivity(activity, 0, android.content.Intent(), android.app.PendingIntent.FLAG_IMMUTABLE)
                 val intent = android.content.Intent("com.douyin.liquiddock.ACTION_DOUYIN_ACTIVE").apply {
                     setClassName("com.douyin.liquiddock", "com.douyin.liquiddock.status.DouyinStatusReceiver")
                     putExtra("token", token)
                     putExtra("version", version)
                     putExtra("tabs", tabs)
                     putExtra("api", api)
                 }
                 activity.sendBroadcast(intent)
             }.onFailure { info("reportMount broadcast failed: ${it.message}") }
         }
     }
 }

 private fun mount(){adjustHost(null);val b=tree(decor).firstOrNull{it.javaClass.name==BAR} as? ViewGroup;if(b==null){info("mount: MainBottomTabContainer not found yet");return};hooks.ensureBarHook(b.javaClass);val parent=b.parent as? FrameLayout;if(parent==null){info("mount: parent is not FrameLayout: ${b.parent?.javaClass?.name}");return};if(!resolve(b)){val ts=tree(b).filter{it.javaClass.name==TAB}.toList();val ps=tree(b).firstOrNull{it.javaClass.name==PUB};info("mount: resolve failed tabs=${ts.size} widths=${ts.map{it.width}} pub=${ps!=null}");return};info("mount: SUCCESS mounting LiquidDockView into ${parent.javaClass.simpleName}, tabs=${targets.size}");val v=LiquidDockView(activity);bar=b;dock=v;v.translationZ=8f*activity.resources.displayMetrics.density;parent.addView(v,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL));reportMount(targets.size);v.setBackdropSource(decor,setOf(v,b));val click:(Int)->Unit={i->guard{targets.getOrNull(i)?.performClick();nextSync=0}};v.setOnTabSelectedListener(click,click);v.setOnActionClickListener{guard{publish?.performClick()}};v.setOnActionLongClickListener{guard{publish?.performLongClick()}};tabHost=tree(decor).firstOrNull{it.javaClass.simpleName=="AwemeFragmentTabHost"}}
 private val hiddenFloats=mutableMapOf<View,Int>()
 private fun restoreFloats(){
     hiddenFloats.forEach { (node,vis) -> if(node.visibility==View.INVISIBLE)node.visibility=vis };hiddenFloats.clear()
 }
 private fun hideDockOverlays(v:LiquidDockView,b:ViewGroup){
     if(activity.packageName!="$HOST.lite" || !b.isShown || !decor.hasWindowFocus() || dockVisualTopOnScreen()<=0){restoreFloats();return}
     fun id(name:String)=activity.resources.getIdentifier(name,"id",activity.packageName)
     // Lite home dump: FrameLayout#f_g > FrameLayout#i1- > FrameLayout#kjm
     // (bag image #efr and caption #c--); treasure label is a sibling of #kjm.
     val outer=decor.findViewById<ViewGroup>(id("f_g"))
     val row=outer?.findViewById<ViewGroup>(id("i1-"))?.takeIf{it.parent===outer && it.isShown}
     val bag=row?.findViewById<FrameLayout>(id("kjm"))?.takeIf{it.parent===row && it.findViewById<ImageView>(id("efr"))!=null}
     val want=mutableSetOf<View>();val r=android.graphics.Rect();val d=v.resources.displayMetrics.density
     fun name(n:View)=n.javaClass.name+":"+if(n.id>0)runCatching{n.resources.getResourceEntryName(n.id)}.getOrDefault("") else ""
     val modal=Regex("dialog|sheet|comment.*(panel|list|input)|edittext",RegexOption.IGNORE_CASE)
     val protected=Regex("comment|input|edit|dialog|sheet|avatar|RecyclerView|ScrollView",RegexOption.IGNORE_CASE)
     if(row!=null && bag!=null && !tree(decor).any{it.isShown && modal.containsMatchIn(name(it)) && it.getGlobalVisibleRect(r) && (it !is ViewGroup || (0 until it.childCount).any { i -> it.getChildAt(i).isShown && it.getChildAt(i).getGlobalVisibleRect(r) })}){
         val pos=IntArray(2);row.getLocationOnScreen(pos);val top=dockVisualTopOnScreen()
         if(pos[1]+row.height>=top && pos[1]<=top+v.barHeightPx){
             for(i in 0 until row.childCount){val n=row.getChildAt(i)
                 if(n!==bag && !(n is TextView && n.text.toString() in setOf("赚钱","开宝箱")))continue
                 n.getLocationOnScreen(pos)
                 if(n.width !in 1..(160*d).roundToInt() || abs(pos[0]+n.width/2-decor.width/2)>40*d)continue
                 if(generateSequence(n){it.parent as? View}.any{a->protected.containsMatchIn(name(a)) || generateSequence<Class<*>>(a.javaClass){it.superclass}.any{it.simpleName in setOf("RecyclerView","NestedScrollView","ScrollView","EditText")}} || tree(n).any{protected.containsMatchIn(name(it))})continue
                 if(n.visibility==View.VISIBLE || n in hiddenFloats)want+=n
             }
         }
     }
     for(n in hiddenFloats.keys-want){val vis=hiddenFloats.remove(n)!!;if(n.visibility==View.INVISIBLE)n.visibility=vis}
     for(n in want)if(n.visibility==View.VISIBLE){hiddenFloats.putIfAbsent(n,n.visibility);n.visibility=View.INVISIBLE}
 }
 private fun visible(v:View,ancestor:View):Boolean{var p:View?=v;while(p!=null && p!==ancestor){if(p.visibility!=View.VISIBLE || (p !in original && p.alpha<=0f))return false;p=p.parent as? View};return true}
 private fun sync(v:LiquidDockView,b:ViewGroup){adjustHost(v);val textViews=mutableListOf<TextView?>();val data=targets.mapIndexed{i,t->val badge=tree(t).firstOrNull{it.javaClass.name=="com.bytedance.dux.badge.DuxBadgeView" && visible(it,b) && it.width>0 && it.height>0};val text=tree(t).filterIsInstance<TextView>().firstOrNull{it.text.isNotBlank() && visible(it,b) && !number.containsMatchIn(it.text)};textViews+=text;val value=badge?.let{view->tree(view).filter{visible(it,b)}.mapNotNull{(it as? TextView)?.text?.toString()?:it.contentDescription?.toString()}.mapNotNull{number.find(it)?.value}.firstOrNull()};DockTab(text?.text?.toString()?:labels[i],if(value?.endsWith('+')==true)100 else value?.toIntOrNull()?:0,badge!=null && value==null)};v.setTabs(data)
 val states=targets.indices.filter{i->tree(targets[i]).any{it.isSelected || it.isActivated}};val hostIndex=tabHost?.currentTab()?.let{if(it in 0..1)it else if(it in 3..4)it-1 else null};val strengths=textViews.map{it?.let{t->Color.luminance(t.currentTextColor)*Color.alpha(t.currentTextColor)*t.alpha}?:0f};val max=strengths.maxOrNull();val bright=strengths.indices.filter{strengths[it]==max}.singleOrNull();val selected=states.singleOrNull()?:hostIndex
 val colors=textViews.map{it?.currentTextColor?.takeIf{c->Color.alpha(c)>128}?.let(Color::luminance)}
 val observed=colors.filterNotNull();val light=observed.isNotEmpty() && (observed.average()<0.35 || (selected?.let(colors::getOrNull)?:1f)<.35f)
 if(observed.isNotEmpty())v.setLightContentHint(light)
 val index=selected?:if(light)null else bright;if(index!=null && index!=previous){v.setSelectedIndex(index,previous!=-1);previous=index}
 syncTop(v,b)
 syncMallSource(v,b)
 pageBadges.sync(previous,setOfNotNull(v,b,topBar,topContainer))
 val rect=android.graphics.Rect();val home=previous==0 || topContainer?.isShown==true
 val live=home && tree(decor).any{it.javaClass.name==LIVE_HOLDER && it.isShown && it.alpha>.1f && it.getGlobalVisibleRect(rect) && rect.height()>decor.height/2}
 v.setLiveFrostedMode(live);topBar?.setLiveFrostedMode(live)
 hideDockOverlays(v,b)
 }
 override fun onPreDraw():Boolean {if(disposed)return true;try{val now=SystemClock.uptimeMillis();if(bar?.isAttachedToWindow==false)unmount();if(bar==null && now>=nextScan){nextScan=now+450;mount()};val b=bar?:return true;val v=dock?:return true;if(now>=nextSync){nextSync=now+120;if(!resolve(b)){unmount();return true};sync(v,b)};for(i in 0 until b.childCount){val child=b.getChildAt(i);original.putIfAbsent(child,child.alpha);if(child.alpha!=0f)child.alpha=0f};if(!b.isShown || !decor.hasWindowFocus())restoreFloats();v.visibility=b.visibility;v.alpha=b.alpha;v.translationY=b.translationY;v.translationX=b.translationX;v.scaleY=b.scaleY;v.scaleX=b.scaleX
 if(lastPhotoLift>0f){val targetY=-lastPhotoLift;photoBars.keys.forEach{pb->if(pb.isAttachedToWindow && abs(pb.translationY-targetY)>0.5f)pb.translationY=targetY}}
 mirrorTop();pageBadges.preDraw()
 val curClear=overlayClearancePx()
 if(curClear>0){overlays.keys.forEach{ov->if(ov.isAttachedToWindow)updateOverlay(ov,curClear+(offsets[ov]?:0))}}
 alignSeekbars()
 val newMargin=0;if(margin!=newMargin){margin=newMargin;v.layoutParams=(v.layoutParams as FrameLayout.LayoutParams).apply{bottomMargin=margin};nextSync=0}
 }catch(e:Throwable){log(e);close()};return true}
 private fun unmount(){mallMargins.forEach{(v,m)->(v.layoutParams as? ViewGroup.MarginLayoutParams)?.let{if(it.bottomMargin==0){it.bottomMargin=m;v.layoutParams=it}}};mallMargins.clear();mallSource=null;boundMall=null;boundTop=null;pageBadges.close();removeTop();offsets.clear();msgLists.forEach{(g,st)->g.clipToPadding=st.first;g.setPadding(g.paddingLeft,g.paddingTop,g.paddingRight,st.second)};msgLists.clear();photoBars.forEach{(v,y)->v.translationY=y};photoBars.clear();seekbars.forEach{(v,y)->v.translationY=y};seekbars.clear();seekMargins.forEach{(v,m)->setSeekMargin(v,m)};seekMargins.clear();overlays.forEach{(v,y)->v.translationY=y};overlays.clear();spaces.forEach{(v,h)->v.layoutParams?.let{if(it.height==0){it.height=h;v.layoutParams=it}}};spaces.clear();hiddenFloats.forEach{(v,vis)->v.visibility=vis};hiddenFloats.clear();original.forEach{(v,a)->v.alpha=a};original.clear();dock?.let{(it.parent as? ViewGroup)?.removeView(it)};bar=null;dock=null;previous=-1;margin=-1;seekClipParents.forEach{it.clipChildren=true};seekClipParents.clear();lastPhotoLift=0f;targets=emptyList();publish=null;tabHost=null}
 fun close(){disposed=true;if(decor.viewTreeObserver.isAlive)decor.viewTreeObserver.removeOnPreDrawListener(this);unmount()}
}
