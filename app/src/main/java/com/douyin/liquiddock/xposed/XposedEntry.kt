package com.douyin.liquiddock.xposed

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

class XposedEntry : IXposedHookLoadPackage {
    private val controllers = Collections.synchronizedMap(WeakHashMap<Activity, DouyinDockController>())
    private val barHook = AtomicBoolean(false)
    private val overlayHook = AtomicBoolean(false)
    private val spaceHook = AtomicBoolean(false)
    private val lifecycleRegistered = AtomicBoolean(false)

    override fun handleLoadPackage(param: XC_LoadPackage.LoadPackageParam) {
        if (param.packageName == "com.douyin.liquiddock") {
            val status = XposedHelpers.findClass("com.douyin.liquiddock.status.ModuleStatus", param.classLoader)
            XposedHelpers.findAndHookMethod(status, "isActivated", de.robv.android.xposed.XC_MethodReplacement.returnConstant(true))
            XposedHelpers.findAndHookMethod(status, "getXposedApiVersion", de.robv.android.xposed.XC_MethodReplacement.returnConstant(XposedBridge.getXposedVersion()))
            return
        }
        if (param.packageName !in SUPPORTED_HOSTS) return
        val mainProcess = param.processName == param.packageName
        if (mainProcess) resetLog(param.packageName)
        guard { HardwareDecodeHook.installIfEnabled(param.classLoader) }
        if (!mainProcess) return
        info("handleLoadPackage entered: pkg=${param.packageName}, proc=${param.processName}")

        // Read-only observation at DecorView level (cannot be bypassed by host Activity subclasses).
        guard {
            val decorCls = Class.forName("com.android.internal.policy.DecorView")
            XposedHelpers.findAndHookMethod(decorCls, "dispatchTouchEvent", MotionEvent::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        guard {
                            val dv = p.thisObject as View
                            val ev = p.args[0] as MotionEvent
                            synchronized(controllers) {
                                controllers.values.firstOrNull { it.decorView === dv }
                            }?.observeBadgeTouch(ev)
                        }
                    }
                })
        }
        installHostClassHooks(param.classLoader)

        guard {
            XposedHelpers.findAndHookMethod(
                Application::class.java,
                "onCreate",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        guard {
                            val app = p.thisObject as Application
                            installHostClassHooks(app.classLoader)
                            if (lifecycleRegistered.compareAndSet(false, true)) {
                                info("Registering ActivityLifecycleCallbacks on ${app.javaClass.name}")
                                app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                                    override fun onActivityCreated(a: Activity, s: Bundle?) {
                                        if (a.javaClass.name == ACT) installHostClassHooks(a.classLoader)
                                    }
                                    override fun onActivityStarted(a: Activity) {}
                                    override fun onActivityResumed(a: Activity) {
                                        onTargetResumed(a)
                                    }
                                    override fun onActivityPaused(a: Activity) {}
                                    override fun onActivityStopped(a: Activity) {}
                                    override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) {}
                                    override fun onActivityDestroyed(a: Activity) {
                                        guard { controllers.remove(a)?.close() }
                                    }
                                })
                            }
                        }
                    }
                }
            )
        }

        guard {
            XposedHelpers.findAndHookMethod(
                Instrumentation::class.java,
                "callActivityOnResume",
                Activity::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        guard {
                            val a = p.args[0] as? Activity ?: return
                            onTargetResumed(a)
                        }
                    }
                }
            )
        }
    }

    private fun onTargetResumed(a: Activity) {
        guard {
            val name = a.javaClass.name
            info("onActivityResumed: $name")
            installHostClassHooks(a.classLoader)
            val isMainCandidate = name == ACT ||
                name.endsWith("SplashActivity") ||
                name.endsWith("MainActivity") ||
                name.contains("AwemeMain") ||
                name.contains("HostMain")
            if (isMainCandidate && !controllers.containsKey(a)) {
                info("Attaching DouyinDockController to $name")
                val c = DouyinDockController(a, this)
                controllers[a] = c
                c.start()
            }
        }
    }

    private fun installHostClassHooks(classLoader: ClassLoader) {
        XposedHelpers.findClassIfExists(BAR, classLoader)?.let(::ensureBarHook)
        XposedHelpers.findClassIfExists(OVERLAY, classLoader)?.let(::ensureOverlayHook)
        XposedHelpers.findClassIfExists(SPACE, classLoader)?.let(::ensureBottomSpaceHook)
    }

    private fun once(flag: AtomicBoolean, install: () -> Unit) {
        if (!flag.compareAndSet(false, true)) return
        try { install() } catch (e: Throwable) { flag.set(false); log(e) }
    }

    private val topHook=AtomicBoolean(false)
    internal fun ensureTopBarHook(topBarClass: Class<*>) = once(topHook) {
        val dispatch = topBarClass.getMethod("dispatchTouchEvent", MotionEvent::class.java)
        XposedBridge.hookMethod(dispatch, object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                if (topBarClass.isInstance(p.thisObject)) guard {
                    if (controllers.values.any { it.ownsTop(p.thisObject) }) p.result = false
                }
            }
        })
        info("Installed top bar touch hook")
    }

    internal fun ensureBarHook(barClass: Class<*>) = once(barHook) {
        val dispatch = barClass.getMethod("dispatchTouchEvent", MotionEvent::class.java)
        XposedBridge.hookMethod(dispatch, object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                if (barClass.isInstance(p.thisObject)) guard {
                    if (controllers.values.any { it.owns(p.thisObject) }) p.result = false
                }
            }
        })
        info("Installed bottom bar touch hook")
    }

    internal fun ensureOverlayHook(overlayClass: Class<*>) {
        // No longer mutating onMeasure; leaf #i7r overlay is lifted cleanly via translationY without affecting media/photo backgrounds.
    }

    internal fun ensureBottomSpaceHook(spaceClass: Class<*>) = once(spaceHook) {
        val measure = generateSequence<Class<*>>(spaceClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredMethod("onMeasure", Integer.TYPE, Integer.TYPE) }.getOrNull() }.first()
        XposedBridge.hookMethod(measure, object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (!spaceClass.isInstance(p.thisObject)) return
                guard {
                    val v = p.thisObject as View
                    if (v.measuredHeight != 0 && controllers.values.any { it.activeFor(v) })
                        XposedHelpers.callMethod(v, "setMeasuredDimension", v.measuredWidthAndState, 0)
                }
            }
        })
        info("Installed BottomSpace measurement hook")
    }
}
