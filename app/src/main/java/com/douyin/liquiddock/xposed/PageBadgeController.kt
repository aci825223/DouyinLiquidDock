package com.douyin.liquiddock.xposed

import android.graphics.Rect
import android.view.*
import android.widget.*
import com.douyin.liquiddock.ui.*
import kotlin.math.abs
import kotlin.math.roundToInt

private const val AVATAR="$HOST.familiar.innerview.titlebar.story.FamiliarStoryPublishWithAvatar"
private const val FRIENDS="$HOST.familiar.innerview.titlebar.addfriend.FamiliarFriendsIcon"
private const val SKY="$HOST.feed.skylight.container.FTSTouchEventFrameLayout"
private const val PROFILE_FRIEND="$HOST.profile.ui.view.ProfileCommonTitleBarButton"
private const val VISITOR="$HOST.social.profilevisitor.VisitorEntranceView"
private const val SEARCH="$HOST.profile.ui.EnhanceSearchBtn"
private const val MENU="$HOST.profile.panda.titlebar.MoleCommonView"

/** Supports mounting one or more non-home top-bar glass layers strictly underneath their respective host controls. */
internal class PageBadgeController(private val decor:View){
    private data class Binding(val title:ViewGroup,val source:View,val buttons:List<GlassTarget>,val inside:Boolean,val extraSkip:Set<View> = emptySet())
    private class Layer(val badge:LiquidGlassBadgesView,val title:ViewGroup,val host:ViewGroup,val branch:View,val clipChildren:Boolean,val clipPadding:Boolean)

    private val rect=Rect(); private val loc=IntArray(2); private val hostLoc=IntArray(2)
    private val pad=(14*decor.resources.displayMetrics.density).roundToInt()
    private val layers=mutableListOf<Layer>()

    private fun onScreen(v:View)=v.isShown && v.alpha>.02f && v.width>0 && v.height>0 && v.getGlobalVisibleRect(rect)
    private fun ancestors(v:View)=generateSequence(v.parent as? ViewGroup){it.parent as? ViewGroup}
    private fun fullRoot(v:View)=ancestors(v).firstOrNull{it is FrameLayout && it.height>decor.height/2}

    private fun findFriendsDailyCapsule(src:View, excludeBar:View):Pair<FrameLayout,View>? {
        decor.getLocationOnScreen(hostLoc)
        val midX=hostLoc[0]+decor.width/2
        val maxY=hostLoc[1]+(decor.height*0.18f).toInt()
        for(tv in tree(src).filterIsInstance<TextView>()){
            if(!onScreen(tv) || tv.text.isNullOrBlank())continue
            if(ancestors(tv).any{it===excludeBar})continue
            tv.getLocationOnScreen(loc)
            if(loc[1]>maxY || abs(loc[0]+tv.width/2-midX)>decor.width/4)continue
            val capsule=ancestors(tv).takeWhile{it!==src}.firstOrNull{it is LinearLayout && it.width in 140..(decor.width*2/3) && it.height in 40..160}?:continue
            val parentFrame=capsule.parent as? FrameLayout ?: continue
            return parentFrame to capsule
        }
        return null
    }

    private fun friends():List<Binding> {
        val avatar=tree(decor).firstOrNull{it.javaClass.name==AVATAR && onScreen(it)}?:return emptyList()
        val bar=ancestors(avatar).firstOrNull{it.javaClass.simpleName=="VisibilityControlledFrameLayout" && tree(it).any{v->v.javaClass.name==FRIENDS}}?:return emptyList()
        val src=ancestors(bar).firstOrNull{it.javaClass.name==SKY}?:fullRoot(bar)?:return emptyList()
        val daily=findFriendsDailyCapsule(src,bar)
        val result=mutableListOf<Binding>()
        val sideButtons=mutableListOf(GlassTarget(avatar,GlassShape.CIRCLE,40f,clearBackground=false))
        if(daily==null){
            val center=tree(bar).firstOrNull{it.javaClass.simpleName.contains("FamiliarTopTab") && onScreen(it)}
            center?.let{sideButtons+=GlassTarget(it,GlassShape.CAPSULE,36f,14f)}
        }
        tree(bar).firstOrNull{it.javaClass.name==FRIENDS && onScreen(it)}?.let{sideButtons+=GlassTarget(it,GlassShape.CIRCLE,40f)}
        val skipSet=if(daily!=null) setOf<View>(bar,daily.first) else setOf<View>(bar)
        result+=Binding(bar,src,sideButtons,inside=true,extraSkip=skipSet)
        if(daily!=null){
            result+=Binding(daily.first,src,listOf(GlassTarget(daily.second,GlassShape.CAPSULE,36f,14f,clearBackground=true)),inside=true,extraSkip=skipSet)
        }
        return result
    }

    private fun messages():List<Binding> {
        val src=tree(decor).firstOrNull{it.javaClass.name==MSG_ROOT && onScreen(it)}?:return emptyList()
        for(text in tree(src).filterIsInstance<TextView>()){
            if(text.text.toString()!="消息" || !onScreen(text))continue
            val bar=ancestors(text).takeWhile{it!==src}.firstOrNull{it.javaClass.simpleName.contains("ConstraintLayout") && it.height in 1..(decor.height/3)}?:continue
            bar.getLocationOnScreen(loc);decor.getLocationOnScreen(hostLoc);if(loc[1]-hostLoc[1]>decor.height/4)continue
            val center=ancestors(text).takeWhile{it!==bar}.firstOrNull{it is LinearLayout}?:continue
            val children=(0 until bar.childCount).map(bar::getChildAt).filter(::onScreen)
            val left=children.filterIsInstance<FrameLayout>().sortedBy{it.left}
            val buttons=mutableListOf<GlassTarget>()
            val menu=left.firstOrNull{it.left<160}
            val style=left.firstOrNull{it!==menu && it.left in 120..360}
            for(v in listOfNotNull(menu,style))buttons+=GlassTarget(v,GlassShape.CIRCLE,38f)
            buttons+=GlassTarget(center,GlassShape.CAPSULE,36f,16f)
            children.filterIsInstance<LinearLayout>().firstOrNull{it!==center && it.left>bar.width/2}?.let{right->
                (0 until right.childCount).map(right::getChildAt).filter{onScreen(it) && it.width>3 && it.height>3}.sortedBy{it.left}.take(2).forEach{buttons+=GlassTarget(it,GlassShape.CIRCLE,38f)}
            }
            return listOf(Binding(bar,src,buttons,inside=true))
        }
        return emptyList()
    }

    private fun profile():List<Binding> {
        val seed=tree(decor).firstOrNull{(it.javaClass.name==SEARCH || it.javaClass.name==MENU) && onScreen(it)}?:return emptyList()
        val bar=ancestors(seed).firstOrNull{it.javaClass.simpleName=="MeasureOnceRelativeLayout2"}?:return emptyList()
        val src=ancestors(bar).firstOrNull{it.height>decor.height/2 && tree(it).any{v->v.javaClass.simpleName=="ProfileBannerLayout"}}?:fullRoot(bar)?:return emptyList()
        val buttons=tree(bar).filter(::onScreen).mapNotNull{when(it.javaClass.name){PROFILE_FRIEND,VISITOR->GlassTarget(it,GlassShape.CAPSULE,33f,10f);SEARCH,MENU->GlassTarget(it,GlassShape.CIRCLE,33f);else->null}}.toList()
        return listOf(Binding(bar,src,buttons,inside=true))
    }

    private fun resolveParent(b:Binding):Pair<ViewGroup,View>? {
        val t=b.title; var child:View=t; var parent=if(b.inside)t else t.parent as? ViewGroup
        while(!b.inside && parent!=null && parent !is FrameLayout && parent !is RelativeLayout && !parent.javaClass.simpleName.contains("ConstraintLayout")){
            child=parent; parent=parent.parent as? ViewGroup
        }
        return parent?.let{it to child}
    }

    fun sync(index:Int, skipped:Set<View>){
        val bindings=when(index){1->friends();2->messages();3->profile();else->emptyList()}
        if(bindings.isEmpty()){close();return}
        val resolved=bindings.mapNotNull{b->resolveParent(b)?.let{b to it}}
        val matches=resolved.size==layers.size && resolved.indices.all{i->
            val (b,pc)=resolved[i]; val l=layers[i]
            l.title===b.title && l.host===pc.first && l.branch===pc.second && l.badge.parent===pc.first
        }
        if(!matches){
            close()
            for((b,pc) in resolved){
                val (parent,child)=pc; val t=b.title
                val view=LiquidGlassBadgesView(t.context).also{it.title=t}
                val oldClipPad=parent.clipToPadding; val oldClipChild=parent.clipChildren
                parent.clipToPadding=false; parent.clipChildren=false
                parent.addView(view,if(b.inside)0 else parent.indexOfChild(child))
                view.layoutParams=view.layoutParams.apply{width=t.width;height=t.height+2*pad}
                layers+=Layer(view,t,parent,child,oldClipChild,oldClipPad)
            }
        }
        val allBadges=layers.map{it.badge}.toSet()
        for(i in layers.indices){
            val b=resolved[i].first; val v=layers[i].badge
            v.setBackdropSource(b.source,skipped+b.title+b.extraSkip+allBadges)
            v.setTargets(b.buttons)
        }
    }

    fun touch(e:MotionEvent){for(l in layers)l.badge.observeTouch(e)}

    fun preDraw(){
        if(layers.isEmpty())return
        for(l in layers){
            val t=l.title; val v=l.badge; val p=l.host
            if(!t.isAttachedToWindow || v.parent!==p){close();return}
            val shown=onScreen(t); v.visibility=if(shown)View.VISIBLE else View.INVISIBLE
            if(!shown)continue
            if(p!==t)v.z=l.branch.z
            var opacity=1f; var a:View?=t; while(a!=null && a!==p){opacity*=a.alpha;a=a.parent as? View}
            v.alpha=opacity
            val lp=v.layoutParams
            if(lp.width!=t.width || lp.height!=t.height+pad*2){lp.width=t.width;lp.height=t.height+pad*2;v.layoutParams=lp}
            t.getLocationOnScreen(loc); p.getLocationOnScreen(hostLoc)
            v.translationX=(loc[0]-hostLoc[0]-v.left+p.scrollX).toFloat()
            v.translationY=(loc[1]-hostLoc[1]-pad-v.top+p.scrollY).toFloat()
            v.updateGeometry()
        }
    }

    fun close(){
        for(l in layers){
            l.badge.release()
            (l.badge.parent as? ViewGroup)?.removeView(l.badge)
            l.host.clipChildren=l.clipChildren
            l.host.clipToPadding=l.clipPadding
        }
        layers.clear()
    }
}
