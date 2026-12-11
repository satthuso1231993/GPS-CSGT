package com.example.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.CapturedPhoto
import com.example.model.OverlayConfig
import com.example.overlay.OverlayRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhotoStorageRepository(private val context: Context) {

    private val stampTypeface: Typeface? by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.roboto) }.getOrNull()
    }

    /**
     * Renders the captured camera bitmap directly into a single 1920x1280 (landscape 3:2) or
     * 1280x1920 (portrait 2:3) output bitmap using a single center-crop + rotate Matrix pass
     * (zero intermediate bitmap copies, zero stretching), burns the exact overlay, and saves JPEG.
     */
    suspend fun stampAndSavePhoto(
        sourceBitmap: Bitmap,
        rotationDegrees: Int,
        cropRect: Rect?,
        config: OverlayConfig,
        mapBitmap: Bitmap?
    ): Result<CapturedPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val swapsAxes = rotationDegrees == 90 || rotationDegrees == 270
            val uprightW = if (swapsAxes) sourceBitmap.height else sourceBitmap.width
            val uprightH = if (swapsAxes) sourceBitmap.width else sourceBitmap.height

            val isLandscape = uprightW >= uprightH
            val targetW = if (isLandscape) 1920 else 1280
            val targetH = if (isLandscape) 1280 else 1920

            val stamped = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(stamped)

            // Uniform scale to fill targetW x targetH (center-crop, 1:1 pixel ratio, zero distortion)
            val scale = maxOf(
                targetW.toFloat() / uprightW.toFloat(),
                targetH.toFloat() / uprightH.toFloat()
            )
            val matrix = Matrix().apply {
                postTranslate(-sourceBitmap.width / 2f, -sourceBitmap.height / 2f)
                if (rotationDegrees != 0) {
                    postRotate(rotationDegrees.toFloat())
                }
                postScale(scale, scale)
                postTranslate(targetW / 2f, targetH / 2f)
            }
            val photoPaint = android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG
            )
            canvas.drawBitmap(sourceBitmap, matrix, photoPaint)
            sourceBitmap.recycle()

            // Burn exact WYSIWYG optical ADD-light overlay directly onto the 1920x1280 canvas
            OverlayRenderer.drawOverlay(
                canvas = canvas,
                width = targetW.toFloat(),
                height = targetH.toFloat(),
                config = config,
                mapBitmap = mapBitmap,
                stampTypeface = stampTypeface,
                isLivePreview = false
            )

            val saved = saveBitmapToGallery(stamped)
            stamped.recycle()
            saved
        }
    }

    private fun saveBitmapToGallery(bitmap: Bitmap): CapturedPhoto {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "SpeedCam_$timestamp.jpg"
        val nowSec = System.currentTimeMillis() / 1000L

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SpeedCamGPS")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Không thể tạo tệp ảnh trong MediaStore")

            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                    throw IllegalStateException("Lỗi nén ảnh JPEG")
                }
            } ?: throw IllegalStateException("Không mở được luồng ghi ảnh")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)

            val id = ContentUris.parseId(uri)
            return CapturedPhoto(id = id, uri = uri, displayName = fileName, dateAddedSec = nowSec)
        } else {
            val picturesDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "SpeedCamGPS"
            )
            if (!picturesDir.exists()) picturesDir.mkdirs()
            val file = File(picturesDir, fileName)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
            }
            val uri = Uri.fromFile(file)
            return CapturedPhoto(
                id = file.hashCode().toLong(),
                uri = uri,
                displayName = fileName,
                dateAddedSec = nowSec
            )
        }
    }

    suspend fun loadSavedPhotos(): List<CapturedPhoto> = withContext(Dispatchers.IO) {
        val result = mutableListOf<CapturedPhoto>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.RELATIVE_PATH
            )
            val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
            val selectionArgs = arrayOf("%SpeedCamGPS%")
            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

            runCatching {
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "SpeedCam.jpg"
                        val dateAdded = cursor.getLong(dateCol)
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        result.add(CapturedPhoto(id, uri, name, dateAdded))
                    }
                }
            }
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "SpeedCamGPS")
            dir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".jpg", ignoreCase = true) }
                ?.sortedByDescending { it.lastModified() }
                ?.forEach { file ->
                    result.add(
                        CapturedPhoto(
                            id = file.hashCode().toLong(),
                            uri = Uri.fromFile(file),
                            displayName = file.name,
                            dateAddedSec = file.lastModified() / 1000L
                        )
                    )
                }
        }
        result
    }

    suspend fun deletePhoto(photo: CapturedPhoto): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (photo.uri.scheme == "content") {
                context.contentResolver.delete(photo.uri, null, null) > 0
            } else {
                val path = photo.uri.path ?: return@runCatching false
                File(path).delete()
            }
        }.getOrDefault(false)
    }
}
