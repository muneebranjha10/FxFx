package io.fxfx

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import android.net.Uri
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal object WallpaperSource {
    private val worker = Executors.newSingleThreadExecutor()
    private val loading = AtomicBoolean(false)
    @Volatile private var bitmap: Bitmap? = null
    @Volatile private var attemptedAt = -60_000L
    @Volatile private var lastRevision = -1L
    fun get(context: Context, revision: Long): Bitmap? {
        val now = SystemClock.uptimeMillis()
        if ((revision != lastRevision || now-attemptedAt > 30_000L) && loading.compareAndSet(false,true)) {
            attemptedAt = now
            lastRevision = revision
            val app = context.applicationContext ?: context
            worker.execute {
                try {
                    val chosen = runCatching { app.contentResolver.openInputStream(Uri.parse("content://io.fxfx.wallpaper/image"))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
                    val native = if (chosen == null) runCatching {
                        val wm = WallpaperManager.getInstance(app)
                        wm.getWallpaperFile(WallpaperManager.FLAG_LOCK)?.use { BitmapFactory.decodeFileDescriptor(it.fileDescriptor) }
                    }.getOrNull() else null
                    bitmap = chosen ?: native
                    if (bitmap == null) FxModule.log("No readable lock wallpaper; stock icon retained. Select matching image in FxFx.")
                } finally { loading.set(false) }
            }
        }
        return bitmap
    }
    fun texture(bitmap: Bitmap, w: Int, h: Int, x: Int, y: Int): BitmapShader {
        val scale = maxOf(w.toFloat()/bitmap.width,h.toFloat()/bitmap.height)
        val matrix = Matrix().apply {
            setScale(scale,scale)
            postTranslate((w-bitmap.width*scale)*0.5f-x,(h-bitmap.height*scale)*0.5f-y)
        }
        return BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix); filterMode=BitmapShader.FILTER_MODE_LINEAR }
    }
}
