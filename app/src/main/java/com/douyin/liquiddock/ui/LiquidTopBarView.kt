package com.douyin.liquiddock.ui

import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.SystemClock
import android.view.*
import kotlin.math.*

data class TopTab(val label:String,val hasDot:Boolean=false)

class LiquidTopBarView(context:Context):View(context){
    private val d=resources.displayMetrics.density
    private val areas=Array(3){RectF()}
    private val body get()=areas[1]
    private val pill=RectF(); private val lens=RectF(); private val empty=RectF()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val expand=Spring();private val pos=Spring();private val frost=Spring()
    private val press=Array(3){Spring()};private val dx=Array(3){Spring()};private val dy=Array(3){Spring()}
    private var tabs=emptyList<TopTab>();private var selected=0
    var onTabSelect:((Int)->Unit)?=null;var onTabReselect:((Int)->Unit)?=null
    var onMore:(()->Unit)?=null;var onSearch:(()->Unit)?=null
    private var scrollPos=0f;private var slot=1f;private var hit=-1;private var pointer=-1
    private var startX=0f;private var startY=0f;private var tx=0f;private var ty=0f
    private var anchor=0;private var downScroll=0f;private var candidate=0;private var moved=false
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private val hold=Runnable{if(hit==1){expand.target=1f;pos.target=candidate.toFloat();invalidate()}}
    private var root:View?=null;private var ignored=emptySet<View>();private var capture:BackdropCapture?=null
    private var layers:Layers?=null;private var last=0L
    fun setBackdropSource(root:View,ignored:Set<View>){capture?.close();capture=null;this.root=root;this.ignored=ignored.toSet();invalidate()}
    fun setLiveFrostedMode(enabled:Boolean){frost.target=if(enabled)1f else 0f;invalidate()}
    fun setTabs(value:List<TopTab>){if(value==tabs)return;cancelGesture();tabs=value.toList();selected=selected.coerceIn(0,max(0,tabs.lastIndex));pos.target=selected.toFloat();invalidate()}
    fun setSelectedIndex(index:Int,animate:Boolean=true){if(hit==1 || index !in tabs.indices)return;selected=index;pos.target=index.toFloat();if(!animate){pos.x=pos.target;pos.v=0f};invalidate()}
    override fun onMeasure(w:Int,h:Int)=setMeasuredDimension(MeasureSpec.getSize(w),resolveSize((70*d).roundToInt(),h))
    private fun geometry(){
        val maxW=max(1f,width-136*d);val n=tabs.size.coerceIn(1,3);val compact=min(maxW,(14+56*n)*d)
        val e=expand.x.coerceIn(0f,1f);val w=compact+(maxW-compact)*e
        slot=max(1f,(compact-14*d)/n)*(1f-.12f*e)
        val half=min(max(0,tabs.lastIndex)/2f,max(0f,(w-14*d-slot)/(2*slot)))
        val end=max(0,tabs.lastIndex).toFloat();val clamped=pos.x.coerceIn(half,end-half)
        scrollPos=clamped+if(pos.x<0)pos.x else if(pos.x>end)pos.x-end else 0f
        for(i in areas.indices){val cx=(when(i){0->37*d;2->width-37*d;else->width/2f})+dx[i].x;val cy=height/2f+dy[i].x;val h=(42+2*press[i].x)*d;val hw=if(i==1)w/2 else h/2;areas[i].set(cx-hw,cy-h/2,cx+hw,cy+h/2)}
        val x=body.centerX()+(pos.x-scrollPos)*slot;val y=body.centerY();pill.set(x-slot*.48f,y-17*d,x+slot*.48f,y+17*d);lens.set(pill);lens.inset(-2*d*e,-4*d*e)
    }
    private fun enabledPart(i:Int)=when(i){0->onMore!=null;2->onSearch!=null;else->tabs.isNotEmpty()}
    private fun labels(c:Canvas){
        c.save();c.clipPath(outline(body));val y=body.centerY();paint.textAlign=Paint.Align.CENTER
        for((i,t) in tabs.withIndex()){
            val x=body.centerX()+(i-scrollPos)*slot;val fade=((body.width()/2-abs(x-body.centerX())-2*d)/(slot*.42f)).coerceIn(0f,1f);if(fade<=0)continue
            val active=i==(if(hit==1 && expand.target>0)candidate else selected);paint.typeface=if(active)Typeface.DEFAULT_BOLD else Typeface.DEFAULT;paint.textSize=14*d;paint.color=if(active)Color.WHITE else 0xd8ffffff.toInt();paint.alpha=(paint.alpha*fade).toInt();paint.textSize*=min(1f,(slot-4*d).coerceAtLeast(1f)/paint.measureText(t.label).coerceAtLeast(1f));c.drawText(t.label,x,y-(paint.ascent()+paint.descent())/2,paint)
            if(t.hasDot){paint.color=Color.argb((255*fade).toInt(),254,44,85);c.drawCircle(x+paint.measureText(t.label)/2,y-8*d,2.5f*d,paint)}
        };c.restore()
    }
    private fun icon(c:Canvas,i:Int){val r=areas[i];c.save();c.translate(r.centerX(),r.centerY());val scale=r.height()/(42*d);c.scale(d*scale,d*scale);paint.color=Color.WHITE;paint.style=Paint.Style.STROKE;paint.strokeCap=Paint.Cap.ROUND;paint.strokeWidth=2f;paint.setShadowLayer(1.2f,0f,.5f,0x55000000)
        if(i==0){for(row in -1..1){val w=if(row==0)6f else 8f;c.drawLine(-w,row*5f,w,row*5f,paint)}}else{c.drawCircle(-1.5f,-1.5f,6f,paint);c.drawLine(3f,3f,8f,8f,paint)};paint.style=Paint.Style.FILL;paint.clearShadowLayer();c.restore()}
    private inner class Layers:GlassLayers(this@LiquidTopBarView,{frost.x},{tx},{ty}){
        val nodes=Array(3){RenderNode("top material $it")};val shadows=Array(3){Shadow()};val base=RenderNode("wheel base");val text=RenderNode("wheel labels");val glassLens=RenderNode("wheel lens");val textLens=RenderNode("wheel glyph lens")
        fun draw(c:Canvas,page:RenderNode?){for(i in areas.indices){if(!enabledPart(i))continue;val r=areas[i];shadows[i].draw(c,r,r.height(),false,1f)
            if(i!=1){material(c,nodes[i],r,page,press[i].x,empty);highlight(c,r,press[i].x);icon(c,i);continue}
            val lift=expand.x.coerceIn(0f,1f);record(base){material(it,nodes[i],r,page,lift,pill)};record(text){labels(it)};c.drawRenderNode(base);c.drawRenderNode(text)
            val op=optics?:continue;if(lift<.001f)continue
            record(glassLens){if(page!=null)it.drawRenderNode(page);it.drawRenderNode(base)};record(textLens){it.drawRenderNode(text)};glassLens.setRenderEffect(op.effect(op.lens,lens,d,lift,body,empty));textLens.setRenderEffect(op.effect(op.glyph,lens,d,lift,body,empty));c.saveLayerAlpha(lens,(lift*255).toInt());c.clipPath(outline(lens));c.drawRenderNode(glassLens);c.drawRenderNode(textLens);highlight(c,lens,lift);c.restore()
        }}
    }
    override fun onDraw(c:Canvas){if(capture?.isCapturing==true)return;val now=SystemClock.uptimeMillis();val dt=((now-last)*.001f).coerceIn(.001f,.05f);last=now
        var anim=expand.step(dt,.68f,320f) or pos.step(dt,.86f,500f) or frost.step(dt,1f,160f);for(i in areas.indices)anim=press[i].step(dt,.65f,400f) or dx[i].step(dt,.66f,400f) or dy[i].step(dt,.66f,400f) or anim
        geometry();if(Build.VERSION.SDK_INT>=31 && c.isHardwareAccelerated){if(capture==null)root?.let{capture=BackdropCapture(this,it,ignored)};capture?.frostedMix=frost.x.coerceIn(0f,1f);(layers?:Layers().also{layers=it}).draw(c,capture?.record());postInvalidateDelayed(33)}else{for(i in areas.indices)if(enabledPart(i)){paint.color=0xee44474c.toInt();c.drawPath(outline(areas[i]),paint);if(i==1){paint.color=0xff282a30.toInt();c.drawPath(outline(pill),paint);labels(c)}else icon(c,i)}};if(anim)postInvalidateOnAnimation()}
    private fun cancelGesture(){removeCallbacks(hold);if(hit>=0){press[hit].target=0f;dx[hit].target=0f;dy[hit].target=0f;parent?.requestDisallowInterceptTouchEvent(false)};hit=-1;pointer=-1;expand.target=0f;pos.target=selected.toFloat();invalidate()}
    override fun onTouchEvent(e:MotionEvent):Boolean{
        if(e.actionMasked==MotionEvent.ACTION_DOWN){geometry();hit=areas.indices.firstOrNull{i->enabledPart(i)&&Region().apply{setPath(outline(areas[i]),Region(0,0,width,height))}.contains(e.x.toInt(),e.y.toInt())}?:return false
            tx=e.x;ty=e.y;startX=tx;startY=ty;moved=false;pointer=e.getPointerId(0);parent?.requestDisallowInterceptTouchEvent(true);if(hit==1){downScroll=scrollPos;anchor=(scrollPos+(tx-body.centerX())/slot).roundToInt().coerceIn(tabs.indices);candidate=anchor;postDelayed(hold,110)}else press[hit].target=1f;invalidate();return true}
        if(hit<0)return false;if(e.actionMasked==MotionEvent.ACTION_CANCEL){cancelGesture();return true};val k=e.findPointerIndex(pointer);if(k<0){cancelGesture();return true};tx=e.getX(k);ty=e.getY(k);val x=tx-startX;val y=ty-startY
        if(hit==1){if(abs(x)>slop)moved=true;if(moved){expand.target=1f;val raw=downScroll-x/slot;val bounded=raw.coerceIn(0f,tabs.lastIndex.toFloat());pos.target=bounded+rubberBand(raw-bounded,.5f);val n=bounded.roundToInt();if(n!=candidate){candidate=n;performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)}};dy[hit].target=rubberBand(y*.3f,4*d)}else{if(hypot(x,y)>slop)moved=true;dx[hit].target=rubberBand(x*.5f,9*d);dy[hit].target=rubberBand(y*.5f,7*d)}
        if(e.actionMasked==MotionEvent.ACTION_UP || (e.actionMasked==MotionEvent.ACTION_POINTER_UP && e.actionIndex==k)){val i=hit;val n=candidate;val repeat=n==selected;if(i==1)selected=n;cancelGesture();if(i==1){performClick();(if(repeat)onTabReselect else onTabSelect)?.invoke(n)}else if(!moved){performClick();(if(i==0)onMore else onSearch)?.invoke()}};invalidate();return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    override fun onDetachedFromWindow(){cancelGesture();capture?.close();capture=null;layers=null;super.onDetachedFromWindow()}
}
