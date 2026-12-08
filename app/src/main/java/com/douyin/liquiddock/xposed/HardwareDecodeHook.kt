package com.douyin.liquiddock.xposed

import android.app.Application
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal object HardwareDecodeHook {
    private var checked = false

    @Synchronized
    fun installIfEnabled(loader: ClassLoader) {
        if (checked) return
        checked = true
        val prefs = XSharedPreferences("com.douyin.liquiddock", "app_prefs")
        prefs.reload()
        if (!prefs.getBoolean("pref_hw_decode", false)) return

        val codecs = runCatching {
            val types = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { !it.isEncoder && isHardwareDecoder(it) }
                .flatMap { it.supportedTypes.asList() }
                .map { it.lowercase(Locale.ROOT) }.toSet()
            Codecs("video/hevc" in types, "video/av01" in types, "video/vvc" in types)
        }.getOrNull()
        info("hwDecode: ${codecs ?: "codec probe unavailable; leaving format capabilities unchanged"}")
        Session(codecs).install(loader)
    }

    private data class Codecs(val hasHwHevc: Boolean, val hasHwAv1: Boolean, val hasHwVvc: Boolean)

    private fun isHardwareDecoder(codec: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= 29) return codec.isHardwareAccelerated
        // No acceleration flag before Q. Use the platform's legacy OMX/C2 naming heuristic.
        val name = codec.name.lowercase(Locale.ROOT)
        return (name.startsWith("omx.") || name.startsWith("c2.")) &&
            !name.startsWith("omx.google.") && !name.startsWith("omx.ffmpeg.") &&
            !name.startsWith("c2.android.") && !name.startsWith("c2.google.") &&
            !name.contains(".sw.") && !name.startsWith("omx.qcom.video.decoder.hevcswvdec")
    }

    private class Session(private val codecs: Codecs?) {
        private val installed = mutableSetOf<Method>()
        private val logged = ConcurrentHashMap.newKeySet<String>()

        fun install(loader: ClassLoader) {
            if (codecs != null && (!codecs.hasHwVvc || !codecs.hasHwAv1)) guard {
                XposedHelpers.findAndHookMethod(Uri.Builder::class.java, "appendQueryParameter",
                    String::class.java, String::class.java, before { p ->
                        val suppress = when (p.args[0] as? String) {
                            "support_bytevc2", "enable_bytevc2", "is_support_bytevc2", "bytevc2_enable", "use_bytevc2" -> !codecs.hasHwVvc
                            "support_av1", "enable_av1", "is_support_av1", "av1_enable" -> !codecs.hasHwAv1
                            else -> false
                        }
                        if (!suppress) return@before
                        p.args[1] = when (p.args[1]) {
                            "1" -> "0"
                            "true" -> "false"
                            else -> return@before
                        }
                    })
            }
            installPlayerHooks(loader)
            guard {
                XposedHelpers.findAndHookMethod(Application::class.java, "onCreate", object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) = guard {
                        installPlayerHooks((p.thisObject as Application).classLoader)
                    }
                })
            }
        }

        private fun installPlayerHooks(loader: ClassLoader) {
            for (name in listOf("com.bytedance.keva.KevaImpl", "com.bytedance.keva.Keva")) guard {
                val cls = XposedHelpers.findClassIfExists(name, loader) ?: return@guard
                if (Modifier.isAbstract(cls.modifiers) && name.endsWith(".Keva")) return@guard
                hookGetter(cls, "getBoolean", java.lang.Boolean.TYPE)
                hookGetter(cls, "getInt", Integer.TYPE)
            }
            guard {
                val cls = XposedHelpers.findClassIfExists("com.ss.ttvideoengine.TTVideoEngine", loader) ?: return@guard
                val setter = cls.getMethod("setIntOption", Integer.TYPE, Integer.TYPE)
                hookOnce(setter, before { p ->
                    if (p.args[0] == 7 && p.args[1] == 0) p.args[1] = 1
                })
            }
        }

        private fun hookGetter(cls: Class<*>, name: String, type: Class<*>) = guard {
            val method = cls.getMethod(name, String::class.java, type)
            if (method.returnType != type) return@guard
            hookOnce(method, before { p ->
                val key = (p.args[0] as? String)?.lowercase(Locale.ROOT) ?: return@before
                val value = overrideFor(key) ?: return@before
                p.result = if (type == java.lang.Boolean.TYPE) value else if (value) 1 else 0
                if (logged.size < 15 && key !in logged) synchronized(logged) {
                    if (logged.size < 15 && logged.add(key)) info("hwDecode: $key -> ${p.result}")
                }
            })
        }

        private fun overrideFor(key: String): Boolean? = when {
            "soft_decode" in key || "software_decode" in key || "force_soft" in key -> false
            codecs?.hasHwVvc == false &&
                ("bytevc2" in key || "bvc2" in key || "h266" in key || "vvc" in key) &&
                ("enable" in key || "support" in key || "open" in key || "use" in key || "decode" in key) -> false
            codecs?.hasHwAv1 == false && "av1" in key &&
                ("soft" in key || "enable" in key || "support" in key || "decode" in key) -> false
            codecs?.hasHwHevc == true -> when (key) {
                "hardware_decode_enable", "player_use_hardware_decode", "enable_h265_hardware_decode",
                "enable_bytevc1_hardware_decode", "ttplayer_hardware_decode" -> true
                else -> null
            }
            else -> null
        }

        // Both loader passes (and inherited Keva getters) may resolve the same Method.
        @Synchronized
        private fun hookOnce(method: Method, callback: XC_MethodHook) {
            if (Modifier.isAbstract(method.modifiers) || method in installed) return
            XposedBridge.hookMethod(method, callback)
            installed.add(method)
        }

        private fun before(action: (XC_MethodHook.MethodHookParam) -> Unit) = object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) = guard { action(p) }
        }
    }
}
