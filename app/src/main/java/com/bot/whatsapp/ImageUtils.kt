package com.bot.whatsapp

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

object ImageUtils {

    const val FILE_LOGO = "custom_brand_logo.png"
    const val FILE_WALLPAPER = "custom_chat_wallpaper.jpg"
    const val FILE_BUBBLE = "custom_bubble_avatar.png"

    fun saveResizedImageFromUri(
        context: Context,
        uri: Uri,
        targetFileName: String,
        maxDimensionPx: Int,
        circularCrop: Boolean
    ): Boolean {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return false

            var sampleSize = 1
            val longest = max(boundsOpts.outWidth, boundsOpts.outHeight)
            while ((longest / sampleSize) > maxDimensionPx * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return false

            val scale = min(
                maxDimensionPx.toFloat() / decoded.width.toFloat(),
                maxDimensionPx.toFloat() / decoded.height.toFloat()
            ).coerceAtMost(1.0f)

            val newW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val newH = (decoded.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (newW != decoded.width || newH != decoded.height) {
                Bitmap.createScaledBitmap(decoded, newW, newH, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val finalBmp = if (circularCrop) {
                cropToCircle(scaled).also {
                    if (it != scaled) scaled.recycle()
                }
            } else {
                scaled
            }

            val outFile = File(context.filesDir, targetFileName)
            FileOutputStream(outFile).use { fos ->
                if (circularCrop || targetFileName.endsWith(".png")) {
                    finalBmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                } else {
                    finalBmp.compress(Bitmap.CompressFormat.JPEG, 86, fos)
                }
            }
            finalBmp.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun cropToCircle(src: Bitmap): Bitmap {
        val size = min(src.width, src.height)
        val xOffset = (src.width - size) / 2
        val yOffset = (src.height - size) / 2
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, size, size)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(src, Rect(xOffset, yOffset, xOffset + size, yOffset + size), rect, paint)
        return output
    }

    fun loadLocalBitmap(context: Context, fileName: String): Bitmap? {
        return try {
            val f = File(context.filesDir, fileName)
            if (!f.exists() || f.length() == 0L) null
            else BitmapFactory.decodeFile(f.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    fun hasLocalImage(context: Context, fileName: String): Boolean {
        val f = File(context.filesDir, fileName)
        return f.exists() && f.length() > 0L
    }

    fun deleteLocalImage(context: Context, fileName: String) {
        try {
            val f = File(context.filesDir, fileName)
            if (f.exists()) f.delete()
        } catch (_: Exception) {}
    }

    fun applyLauncherIconStyle(context: Context, styleInput: String): String {
        val s = styleInput.trim().lowercase()
        val targetAlias = when {
            s.contains("stealth") || s.contains("black") || s.contains("dark") -> ".AliasStealth"
            s.contains("emerald") || s.contains("green") -> ".AliasEmerald"
            s.contains("gold") || s.contains("vip") || s.contains("yellow") -> ".AliasGold"
            s.contains("purple") || s.contains("cyber") || s.contains("violet") -> ".AliasPurple"
            s.contains("minimal") || s.contains("white") || s.contains("light") -> ".AliasMinimal"
            else -> ".AliasDefault"
        }

        val allAliases = listOf(
            ".AliasDefault",
            ".AliasStealth",
            ".AliasEmerald",
            ".AliasGold",
            ".AliasPurple",
            ".AliasMinimal"
        )

        val pm = context.packageManager
        val pkg = context.packageName

        pm.setComponentEnabledSetting(
            ComponentName(pkg, pkg + targetAlias),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )

        for (alias in allAliases) {
            if (alias != targetAlias) {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, pkg + alias),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
        return targetAlias.removePrefix(".Alias")
    }
}
