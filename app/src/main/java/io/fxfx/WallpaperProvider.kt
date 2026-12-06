package io.fxfx

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import java.io.File

class WallpaperProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw java.io.FileNotFoundException()
        val callers = ctx.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
        val caller = callingPackage
        if (caller == null || caller !in setOf("com.android.systemui", "com.samsung.android.biometrics.app.setting") || callers.none { it == caller }) throw SecurityException("Not a scoped package")
        if (mode != "r" || uri.path != "/image") throw java.io.FileNotFoundException()
        return ParcelFileDescriptor.open(File(ctx.filesDir,"wallpaper.jpg"),ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri) = "image/jpeg"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
}
