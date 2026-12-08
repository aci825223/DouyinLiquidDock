package com.douyin.liquiddock.ui

import android.content.Context
import android.graphics.*
import android.os.*
import android.view.*
import kotlin.math.*

data class DockTab(val label:String,val badgeCount:Int=0,val hasDot:Boolean=false)

class LiquidDockView(context:Context):View(context){
 private val d get()=resources.displayMetrics.density
 private var tabs=listOf("首页","朋友","消息","我").map(::DockTab)
 internal val barHeightPx:Int get()=(g.height*d).roundToInt()
 private var sel=0;private var light=false
 private var select:((Int)->Unit)?=null;private var reselect:((Int)->Unit)?=null
 private var action:(()->Unit)?=null;private var longAction:(()->Unit)?=null
 private var root:View?=null;private var ignored=emptySet<View>();private var capture:BackdropCapture?=null
 private var layers:Layers?=null
 private val sim=DockSpringPhysics{invalidate()};private var g=dockGeometry(360f)
 private val body=RectF();private val fab=RectF();private val pill=RectF();private val lens=RectF();private val empty=RectF()
 private var slot=1f;private var x0=0f;private var tx=0f;private var ty=0f;private var startX=0f;private var startY=0f;private var anchor=0f;private var startIndex=0;private var moved=false;private var longDone=false;private var live=false;private var pending=-1;private var finger=-1;private var fabHeld=false
 private val dwell=Runnable{if(sim.held && pending in 0..3 && pending!=sel){live=true;commit(pending,false)}}
 private val longClick=Runnable{if(finger>=0 && sim.fab.target==1f && !moved){longDone=true;performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);longAction?.invoke()}}
 private val paint=Paint(3);private val bold=Typeface.create("sans-serif-medium",Typeface.NORMAL)
 private fun ui(f:()->Unit){if(Looper.myLooper()==Looper.getMainLooper())f() else post{f()}}
 fun setTabs(tabs:List<DockTab>){val snap=tabs.toList();require(snap.size==4);ui{if(this.tabs!=snap){this.tabs=snap;invalidate()}}}
 fun setSelectedIndex(index:Int,animate:Boolean=true)=ui{if(index in 0..3 && (sel!=index || !animate)){cancel();sel=index;sim.pos.target=index.toFloat();if(!animate){sim.pos.x=sim.pos.target;sim.pos.v=0f};sim.wake()}}
 fun setTabBadge(index:Int,count:Int,hasDot:Boolean=false)=ui{if(index in 0..3)setTabs(tabs.mapIndexed{i,t->if(i==index)t.copy(badgeCount=count,hasDot=hasDot)else t})}
 fun setOnTabSelectedListener(onSelect:(Int)->Unit,onReselect:((Int)->Unit)?=null)=ui{select=onSelect;reselect=onReselect}
 fun setOnActionClickListener(listener:(()->Unit)?)=ui{action=listener};fun setOnActionLongClickListener(listener:(()->Unit)?)=ui{longAction=listener}
 fun setLightContentHint(isLight:Boolean)=ui{if(light!=isLight){light=isLight;invalidate()}}
 fun setLiveFrostedMode(enabled:Boolean)=ui{val t=if(enabled)1f else 0f;if(t!=sim.frost.target){sim.frost.target=t;sim.wake()}}
 fun setBackdropSource(contentRoot:View,ignoredViews:Set<View>){val skip=ignoredViews.toSet();ui{capture?.close();capture=null;root=contentRoot;ignored=skip;invalidate()}}
 override fun onMeasure(w:Int,h:Int){val width=MeasureSpec.getSize(w);g=dockGeometry(width/d);setMeasuredDimension(width,resolveSize(ceil((g.layoutHeight+14f)*d).toInt(),h))}
 private fun rect(r:RectF,x:Float,y:Float,w:Float,h:Float){r.set(x-w/2,y-h/2,x+w/2,y+h/2)}
 private fun geometry(){val h=g.height*d;val w=g.bodyWidth*d;val gap=g.actionGap*d;val left=(width-w-gap-h)/2;val zoom=1+sim.press.x*.045f;val maxShiftX=max(g.maxPanelShift*d,14*d);val maxShiftY=9*d;val pullX=(abs(sim.shift.x)/maxShiftX).coerceIn(0f,1.4f);val pullY=(abs(sim.shiftY.x)/maxShiftY).coerceIn(0f,1.4f);val stretchX=1f+pullX*.045f-pullY*.022f;val stretchY=1f-pullX*.032f+pullY*.042f;val cx=left+w/2+sim.shift.x;val cy=height/2f+sim.shiftY.x;rect(body,cx,cy,w*zoom*stretchX,h*zoom*stretchY);val fabPullX=(abs(sim.fabX.x)/(10*d)).coerceIn(0f,1.3f);val fabPullY=(abs(sim.fabY.x)/(10*d)).coerceIn(0f,1.3f);val fabScale=1f+.07f*sim.fab.x;rect(fab,left+w+gap+h/2+sim.fabX.x,height/2f+sim.fabY.x,h*fabScale*(1f+fabPullX*.05f-fabPullY*.03f),h*fabScale*(1f-fabPullX*.03f+fabPullY*.05f));slot=g.slotWidth(4)*d*zoom*stretchX;x0=body.left+g.listInsetH*d*zoom*stretchX+slot/2;val x=x0+sim.pos.x*slot;val pw=g.slotWidth(4)*d*g.restWidthRatio;val ph=g.pillHeight*d;rect(pill,x,cy,pw*zoom*stretchX,ph*zoom*stretchY);val v=if(abs(sim.pos.v)>abs(sim.speed.x))sim.pos.v else sim.speed.x;val lw=(pw*dockLensScaleX(sim.sx.x,v,g)).roundToInt();val lh=(ph*dockLensScaleY(sim.sy.x,v,g)).roundToInt();val l=(x-lw/2f).roundToInt();val t=(cy-lh/2f).roundToInt();lens.set(l.toFloat(),t.toFloat(),(l+lw).toFloat(),(t+lh).toFloat())}
 private fun contains(r:RectF,x:Float,y:Float):Boolean{if(!r.contains(x,y))return false;val path=outline(r);return Region().apply{setPath(path,Region(floor(r.left).toInt(),floor(r.top).toInt(),ceil(r.right).toInt(),ceil(r.bottom).toInt()))}.contains(x.toInt(),y.toInt())}
 private fun commit(i:Int,repeat:Boolean){if(i!=sel){sel=i;performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);select?.invoke(i)}else if(repeat)reselect?.invoke(i)}
 private fun cancel(){removeCallbacks(dwell);removeCallbacks(longClick);pending=-1;finger=-1;fabHeld=false;sim.fab.target=0f;sim.fabX.target=0f;sim.fabY.target=0f;sim.held=false;sim.shift.target=0f;sim.shiftY.target=0f;sim.pos.target=sel.toFloat();parent?.requestDisallowInterceptTouchEvent(false);sim.wake()}
 override fun performClick():Boolean{super.performClick();return true}
 override fun onTouchEvent(e:MotionEvent):Boolean{when(e.actionMasked){MotionEvent.ACTION_DOWN->{geometry();val button=contains(fab,e.x,e.y);if(!button && !contains(body,e.x,e.y))return false;finger=e.getPointerId(0);tx=e.x;ty=e.y;startX=tx;startY=ty;startIndex=sel;moved=false;live=false;longDone=false;parent?.requestDisallowInterceptTouchEvent(true);performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);if(button){fabHeld=true;sim.fab.target=1f;postDelayed(longClick,ViewConfiguration.getLongPressTimeout().toLong())}else{fabHeld=false;anchor=((tx-x0)/slot).roundToInt().coerceIn(0,3).toFloat();sim.held=true;sim.pos.target=anchor;trackDwell(anchor.toInt())};sim.wake();return true}
 MotionEvent.ACTION_CANCEL->{cancel();return true}}
 val i=e.findPointerIndex(finger);if(i<0)return false;val x=e.getX(i);val y=e.getY(i);val slop=ViewConfiguration.get(context).scaledTouchSlop;if(abs(x-startX)>slop || abs(y-startY)>slop){moved=true;if(fabHeld)removeCallbacks(longClick)}
 if(e.actionMasked==MotionEvent.ACTION_MOVE){if(sim.held){val raw=anchor+(x-startX)/slot;sim.pos.target=raw.coerceIn(0f,3f);val overscrollPx=(raw-sim.pos.target)*slot;val followPx=(x-startX)*.08f;val maxShiftX=max(g.maxPanelShift*d,14*d);sim.shift.target=rubberBand(overscrollPx*.72f+followPx,maxShiftX);sim.shiftY.target=rubberBand((y-startY)*.45f,9*d);sim.speed.target=((x-tx)/slot*1000/(e.eventTime-sim.lastInput).coerceAtLeast(1)).coerceIn(-40f,40f);sim.lastInput=e.eventTime;trackDwell(sim.pos.target.roundToInt());sim.wake()}else if(fabHeld){sim.fabX.target=rubberBand((x-startX)*.55f,10*d);sim.fabY.target=rubberBand((y-startY)*.55f,10*d);sim.wake()}};tx=x;ty=y
 if(e.actionMasked==MotionEvent.ACTION_UP || (e.actionMasked==MotionEvent.ACTION_POINTER_UP && e.actionIndex==i)){if(sim.held){val n=(anchor+(x-startX)/slot).roundToInt().coerceIn(0,3);commit(n,!live && !moved && n==startIndex);performClick()}else if(fabHeld && !longDone && (contains(fab,x,y) || hypot((x-startX).toDouble(),(y-startY).toDouble())<fab.width()*.75)){performClick();action?.invoke()};cancel()};return true}
 private fun trackDwell(n:Int){if(pending==n)return;removeCallbacks(dwell);pending=n;if(n!=sel)postDelayed(dwell,95)}
 private fun labels(c:Canvas){
     paint.textAlign=Paint.Align.CENTER
     for((i,t) in tabs.withIndex()){
         val x=x0+i*slot
         paint.typeface=bold;paint.textSize=body.height()*.228f
         paint.color=if(i==sel)Color.WHITE else 0xf0ffffff.toInt()
         paint.setShadowLayer(2.2f*d,0f,.6f*d,0x55000000)
         c.drawText(t.label,x,body.centerY()-(paint.ascent()+paint.descent())/2,paint);paint.clearShadowLayer()
         if(t.badgeCount<=0 && !t.hasDot)continue
         val anchor=x+paint.measureText(t.label)/2-3*d
         // Reserve both the slot gutter and the overhang of a neighboring resting pill.
         val gutter=max(5*d,(pill.width()-slot)/2+1*d)
         val right=x+slot/2-gutter;val left=x-slot/2+gutter
         val available=right-left;if(available<=0f)continue
         paint.color=0xfffe2c55.toInt()
         if(t.badgeCount<=0){val r=min(3*d,available/2);c.drawCircle((anchor+r).coerceIn(left+r,max(left+r,right-r)),max(body.top+d+r,body.centerY()-body.height()*.19f),r,paint);continue}
         val text=if(t.badgeCount>99)"99+" else t.badgeCount.toString()
         paint.typeface=Typeface.DEFAULT_BOLD;paint.textSize=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,9.5f,resources.displayMetrics)
         val h=min(15.5f*d,body.height()*.38f);val pad=min(4.5f*d,available*.18f)
         paint.textSize*=minOf(1f,(available-2*pad)/paint.measureText(text),h*.88f/(paint.descent()-paint.ascent()))
         val w=min(available,max(h,paint.measureText(text)+2*pad));val end=(anchor+w).coerceIn(min(right,left+w),right)
         val top=max(body.top+3f*d,body.centerY()-body.height()*.215f-h/2)
         c.drawRoundRect(end-w,top,end,top+h,h/2,h/2,paint);paint.color=Color.WHITE
         c.drawText(text,end-w/2,top+h/2-(paint.ascent()+paint.descent())/2,paint)
     }
 }
 private fun fill(c:Canvas,r:RectF,color:Int){paint.color=color;c.drawPath(outline(r),paint)}
 private fun icon(c:Canvas){paint.color=0xf5ffffff.toInt();paint.setShadowLayer(2.2f*d,0f,.6f*d,0x55000000);paint.strokeWidth=fab.height()*.053f;paint.strokeCap=Paint.Cap.ROUND;val x=fab.centerX();val y=fab.centerY();val a=fab.height()*.184f;c.drawLine(x-a,y,x+a,y,paint);c.drawLine(x,y-a,x,y+a,paint);paint.clearShadowLayer()}
 override fun onDraw(c:Canvas){if(capture?.isCapturing==true)return;geometry();if(Build.VERSION.SDK_INT>=31 && c.isHardwareAccelerated){if(capture==null)root?.let{capture=BackdropCapture(this,it,ignored)};val l=layers?:Layers().also{layers=it};capture?.frostedMix=sim.frost.x.coerceIn(0f,1f);l.draw(c,capture?.record());if(root!=null)postInvalidateDelayed(33)}else{fill(c,body,0xeb373737.toInt());fill(c,fab,0xeb373737.toInt());fill(c,pill,0x55000000);labels(c);icon(c)}}
 override fun onDetachedFromWindow(){cancel();sim.stop();capture?.close();capture=null;layers=null;super.onDetachedFromWindow()}
 private inner class Layers:GlassLayers(this@LiquidDockView,{sim.frost.x},{tx},{ty}){
 val recordedBaseNode=RenderNode("recordedBase");val recordedLabelsNode=RenderNode("recordedLabels");val glass=RenderNode("body material");val plus=RenderNode("action material");val dropletNode=RenderNode("page and base");val labelDropletNode=RenderNode("transparent glyphs")
 val shadows=listOf(Shadow(),Shadow(),Shadow())
 fun draw(c:Canvas,page:RenderNode?){shadows[0].draw(c,body,body.height(),false,1f);shadows[1].draw(c,fab,fab.height(),false,1f);material(c,plus,fab,page,sim.fab.x*.6f,empty);highlight(c,fab,sim.fab.x);icon(c);record(recordedBaseNode){material(it,glass,body,page,sim.press.x,pill)};record(recordedLabelsNode){labels(it)};c.drawRenderNode(recordedBaseNode);val speed=if(abs(sim.pos.v)>abs(sim.speed.x))sim.pos.v else sim.speed.x;val rise=(dockLensScaleY(sim.sy.x,speed,g)-1f)/(g.pressedPillHeight/g.pillHeight-1f);val lift=(.78f*rise.coerceIn(0f,1.15f)+.22f*max(0f,sim.press.x)).coerceIn(0f,1.15f);val alpha=(lift/.14f).coerceIn(0f,1f);if(lift>.001f)shadows[2].draw(c,lens,body.height(),true,min(lift,1f)*alpha);c.drawRenderNode(recordedLabelsNode);val op=optics;if(op!=null && lift>.001f){val local=RectF(0f,0f,lens.width(),lens.height());val b=RectF(body).apply{offset(-lens.left,-lens.top)};record(dropletNode,lens){if(page!=null)it.drawRenderNode(page);it.drawRenderNode(recordedBaseNode)};record(labelDropletNode,lens){it.drawRenderNode(recordedLabelsNode)};dropletNode.setRenderEffect(op.effect(op.lens,local,d,lift,b,empty));labelDropletNode.setRenderEffect(op.effect(op.glyph,local,d,lift,b,empty));c.saveLayerAlpha(lens,(255*alpha).roundToInt());c.clipPath(outline(lens));c.drawRenderNode(dropletNode);c.drawRenderNode(labelDropletNode);highlight(c,lens,sim.press.x);c.restore()}else if(op==null)highlight(c,pill,sim.press.x)}
 }
 }
