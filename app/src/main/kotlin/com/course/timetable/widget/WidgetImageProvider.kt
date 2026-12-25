package com.course.timetable.widget

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * 为桌面小组件的 ImageView 提供周课表截图（PNG）读取。
 * 图片保存在 filesDir/widget/ 下，通过 grantUriPermission 临时授权给桌面宿主。
 */
class WidgetImageProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/png"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("no context")
        val name = uri.lastPathSegment ?: throw FileNotFoundException("no file")
        if (!NAME_PATTERN.matches(name)) throw FileNotFoundException("invalid name")
        val file = File(File(ctx.filesDir, DIR_NAME), name)
        if (!file.exists()) throw FileNotFoundException(name)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        const val DIR_NAME = "widget"
        const val AUTHORITY_SUFFIX = ".widgetimage"
        val NAME_PATTERN = Regex("^week_\\d+_\\d+\\.png$")
    }
}