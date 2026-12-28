package de.nullhundert.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import java.io.File
import kotlin.math.ceil
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Eigene Fotos als Profilbild, quadratisch und klein im Ordner der App. */
object Photos {

    private const val SIZE = 384

    private fun folder(context: Context) = File(context.filesDir, "profile")

    /** Nimmt die Mitte des Fotos und liefert den Dateinamen. Wirft IOException. */
    suspend fun keep(context: Context, source: Uri, carId: String): String = withContext(Dispatchers.IO) {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, source)) { decoder, info, _ ->
            val scale = SIZE.toDouble() / min(info.size.width, info.size.height)
            val width = ceil(info.size.width * scale).toInt()
            val height = ceil(info.size.height * scale).toInt()
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(width, height)
            val left = (width - SIZE) / 2
            val top = (height - SIZE) / 2
            decoder.crop = Rect(left, top, left + SIZE, top + SIZE)
        }
        folder(context).mkdirs()
        val name = "$carId-${System.currentTimeMillis()}.jpg"
        File(folder(context), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        name
    }

    /** null, wenn die Datei fehlt, etwa bei einem gelöschten Auto. */
    fun load(context: Context, name: String): Bitmap? = BitmapFactory.decodeFile(File(folder(context), name).path)

    /** Löscht Fotos, die zu keinem Auto mehr gehören. */
    fun tidy(context: Context) {
        val used = Runs.cars.mapNotNull { it.photo }
        folder(context).listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }
}
