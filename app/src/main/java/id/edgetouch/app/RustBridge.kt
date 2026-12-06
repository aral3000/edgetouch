package id.edgetouch.app

import android.content.Context
import java.io.File

data class ConfigSnapshot(
    val side: Int,
    val yPercent: Int,
    val opacityPercent: Int,
    val isExpanded: Boolean
)

object RustBridge {
    @Volatile
    private var initialized = false

    init {
        System.loadLibrary("edgetouch")
    }

    @JvmStatic
    external fun nativeInit(configPath: String)

    @JvmStatic
    external fun nativeGetConfigPacked(): Int

    @JvmStatic
    external fun nativeSetConfig(side: Int, yPercent: Int, opacityPercent: Int): Int

    @JvmStatic
    external fun nativeSaveConfig(): Boolean

    @JvmStatic
    external fun nativeSetExpanded(expanded: Boolean): Boolean

    @JvmStatic
    external fun nativeComputeWindowY(
        screenHeight: Int,
        handleHeight: Int,
        stripHeight: Int
    ): Int

    @JvmStatic
    external fun nativeOnActionClick(actionId: Int): Int

    fun ensureInit(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                val cfgFile = File(context.applicationContext.filesDir, "config.cfg")
                nativeInit(cfgFile.absolutePath)
                initialized = true
            }
        }
    }

    fun getConfig(): ConfigSnapshot = unpack(nativeGetConfigPacked())

    fun unpack(packed: Int): ConfigSnapshot = ConfigSnapshot(
        side = packed and 0xFF,
        yPercent = (packed ushr 8) and 0xFF,
        opacityPercent = (packed ushr 16) and 0xFF,
        isExpanded = ((packed ushr 24) and 0xFF) != 0
    )
}
