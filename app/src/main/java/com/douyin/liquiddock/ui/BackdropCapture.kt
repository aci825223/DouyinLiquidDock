package com.douyin.liquiddock.ui

import android.graphics.*
import kotlin.math.roundToInt
import android.os.*
import android.view.*

/** Accessed on the UI thread; PixelCopy completion is handed back before swapping buffers. */
internal class BackdropCapture(private val owner: View, private val root: View, private val ignored: Set<View>) {
    private companion object {
        val sawSurface=java.util.concurrent.atomic.AtomicBoolean(false)
        val sawResult=java.util.concurrent.atomic.AtomicBoolean(false)
    }
    var frostedMix=0f
    val backdropNode = RenderNode("page strip")
    var isCapturing=false; private set
    private val main=Handler(Looper.getMainLooper())
    private var thread: HandlerThread?=null
    private var closed=false
    private var busy=false
    private var last=-100L
    private var front:Bitmap?=null
    private var spare:Bitmap?=null
    private var previous:SurfaceView?=null
    private var sampleGeneration=0
    private var dest=Rect()
    private val filter=Paint(Paint.FILTER_BITMAP_FLAG)
    private val ownerPos=IntArray(2);private val rootPos=IntArray(2);private val windowPos=IntArray(2);private val surfacePos=IntArray(2)
    private val area=Rect();private val global=Rect();private val hit=Rect()
    private val excluded=(ignored+owner).toTypedArray()
    private val branches=java.util.IdentityHashMap<View,Boolean>()
    private val orders=ArrayList<IntArray>()
    // Stable z-order traversal with per-depth scratch arrays (no list/sort allocation per group).
    private fun order(g:ViewGroup,level:Int):IntArray {
        while(orders.size<=level)orders.add(IntArray(8));var indices=orders[level]
        if(indices.size<g.childCount){indices=IntArray(g.childCount+8);orders[level]=indices}
        for(i in 0 until g.childCount){var j=i;val z=g.getChildAt(i).z;while(j>0 && g.getChildAt(indices[j-1]).z>z){indices[j]=indices[j-1];j--};indices[j]=i}
        return indices
    }
    private fun top(v:View,area:Rect,level:Int):SurfaceView? {
        if(v in ignored || v===owner || v.visibility!=View.VISIBLE || v.alpha<=0f || !v.isAttachedToWindow)return null
        // A group drawn wholesale would replay its children's live RenderNodes. Never
        // replay a SurfaceView position listener under the strip's local transform.
        if(v is SurfaceView || v is LiquidGlassBadgesView || v is LiquidDockView || v is LiquidTopBarView){
            var p=v.parent as? View
            while(p!=null && p!==root && branches.put(p,true)==null)p=p.parent as? View
            if(v is SurfaceView && v.holder.surface.isValid && v.getGlobalVisibleRect(hit) && hit.intersect(area) &&
                hit.width()>=4 && hit.height()>=4 && hit.width().toLong()*hit.height()>=area.width().toLong()*area.height()/100)return v
        }
        var best:SurfaceView?=null
        if(v is ViewGroup){val indices=order(v,level);for(i in v.childCount-1 downTo 0){val next=top(v.getChildAt(indices[i]),area,level+1);if(best==null)best=next}}
        return best
    }
    private val lifecycle=object:SurfaceHolder.Callback {
        private fun reset(){sampleGeneration++;front=null}
        override fun surfaceCreated(holder:SurfaceHolder)=reset()
        override fun surfaceDestroyed(holder:SurfaceHolder)=reset()
        override fun surfaceChanged(holder:SurfaceHolder,format:Int,width:Int,height:Int)=reset()
    }
    private val lastClip=Rect()
    private fun sample(area:Rect) {
        root.rootView.getLocationOnScreen(windowPos);global.set(area);global.offset(-windowPos[0],-windowPos[1])
        val sv=top(root,global,0)
        if(sv!==previous){previous?.holder?.removeCallback(lifecycle);sv?.holder?.addCallback(lifecycle)}
        val valid=sv!=null && sv.getGlobalVisibleRect(hit) && hit.intersect(global)
        if(sv!==previous || !valid || lastClip!=hit){
            front=null;previous=sv;sampleGeneration++;lastClip.set(hit)
        }
        if(sv==null || !valid)return
        val now=SystemClock.uptimeMillis();if(now-last<33 || busy)return
        last=now;val token=sampleGeneration
        if(sawSurface.compareAndSet(false,true)) android.util.Log.i("DouyinLiquidDock","First visible SurfaceView: ${sv.javaClass.name} (${sv.width}x${sv.height})")
        val p=surfacePos;sv.getLocationOnScreen(p);if(!sv.getGlobalVisibleRect(hit))return
        hit.offset(windowPos[0],windowPos[1]); if(!hit.intersect(area)||sv.width<=0||sv.height<=0)return
        val dst=Rect(hit).apply { offset(-area.left,-area.top) }; hit.offset(-p[0],-p[1]);val frame=sv.holder.surfaceFrame
        val src=if(frame.width()>0 && frame.height()>0) {
            Rect(
                (hit.left*frame.width()/sv.width).coerceIn(0,frame.width()),
                (hit.top*frame.height()/sv.height).coerceIn(0,frame.height()),
                (hit.right*frame.width()/sv.width).coerceIn(0,frame.width()),
                (hit.bottom*frame.height()/sv.height).coerceIn(0,frame.height())
            ).takeIf { !it.isEmpty }
        } else null
        val w=(dst.width()+3)/4;val h=(dst.height()+3)/4
        if(w<=0 || h<=0)return
        val b=spare?.takeIf {it.width==w && it.height==h}?:Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);spare=null
        val t=thread?:HandlerThread("LiquidDock strip").also{it.start();thread=it};busy=true
        try {
            val cb=PixelCopy.OnPixelCopyFinishedListener{result->if(sawResult.compareAndSet(false,true)) android.util.Log.i("DouyinLiquidDock","First PixelCopy result=$result (SUCCESS=${PixelCopy.SUCCESS}), strip=${w}x$h");main.post { busy=false;if(!closed && token==sampleGeneration && sv.isAttachedToWindow && sv.holder.surface.isValid && result==PixelCopy.SUCCESS){spare=front;front=b;dest=dst;owner.invalidate()}else {spare=b;front=null} }}
            if(src!=null) PixelCopy.request(sv,src,b,cb,Handler(t.looper)) else PixelCopy.request(sv,b,cb,Handler(t.looper))
        }catch(_:RuntimeException){busy=false;spare=b;front=null}
    }
    fun record():RenderNode {
        if(isCapturing)return backdropNode
        val w=owner.width;val h=owner.height;val p=ownerPos;val q=rootPos;owner.getLocationOnScreen(p);root.getLocationOnScreen(q);area.set(p[0],p[1],p[0]+w,p[1]+h);branches.clear();sample(area)
        backdropNode.setPosition(0,0,w,h);val c=backdropNode.beginRecording();isCapturing=true
        // Never reference a live display list belonging to either overlay.
        for(skip in excluded){var parent=skip.parent as? View;while(parent!=null && parent!==root){branches[parent]=true;parent=parent.parent as? View}}
        fun draw(v:View,level:Int){
            if(v is SurfaceView){
                if(v===previous)front?.let { bitmap ->
                    v.getLocationOnScreen(surfacePos)
                    val local=Rect(dest).apply{offset(area.left-surfacePos[0],area.top-surfacePos[1])}
                    c.drawBitmap(bitmap,null,local,filter)
                };return
            }
            if(v is LiquidDockView || v is LiquidTopBarView || v is LiquidGlassBadgesView)return
            if(v !is ViewGroup || (v!==root && v !in branches)){v.draw(c);return}
            v.background?.draw(c)
            val indices=order(v,level);for(i in 0 until v.childCount){val child=v.getChildAt(indices[i])
                if(child===owner || child in ignored || child.visibility!=View.VISIBLE || child.alpha<=0f)continue
                val save=c.save();c.translate((child.left-v.scrollX).toFloat(),(child.top-v.scrollY).toFloat());c.concat(child.matrix)
                if(v.clipChildren)c.clipRect(0,0,child.width,child.height)
                if(child.alpha<1f)c.saveLayerAlpha(0f,0f,child.width.toFloat(),child.height.toFloat(),(255*child.alpha).toInt())
                if(!v.clipChildren || !c.quickReject(0f,0f,child.width.toFloat(),child.height.toFloat()))draw(child,level+1);c.restoreToCount(save)
            };v.foreground?.draw(c)
        }
        try {c.drawColor(0xFF14161A.toInt());val save=c.saveLayer(0f,0f,w.toFloat(),h.toFloat(),null);c.translate((q[0]-p[0]).toFloat(),(q[1]-p[1]).toFloat());draw(root,0);c.restoreToCount(save)
            if(frostedMix>.001f)c.drawColor(Color.argb((frostedMix*212).roundToInt(),150,155,165))
        }finally{backdropNode.endRecording();isCapturing=false};return backdropNode
    }
    fun close(){closed=true;previous?.holder?.removeCallback(lifecycle);thread?.quitSafely();backdropNode.discardDisplayList();front=null;spare=null}
}
