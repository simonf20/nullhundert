package de.nullhundert.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PdfLayoutCallback
import android.print.PdfWriteCallback
import android.print.PrintAttributes
import android.print.PrintDocumentInfo
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Als was sich eine Fahrt teilen lässt. LINK trägt die Fahrt in sich, SEND ist die CSV mit Anleitung, die letzten beiden speichern nur auf dem Handy. */
enum class ShareKind(val title: Int, val detail: Int, val ending: String, val type: String, val full: Boolean = false) {
    LINK(R.string.share_link, R.string.share_link_detail, "", ""),
    PDF(R.string.share_pdf, R.string.share_pdf_detail, "pdf", "application/pdf"),
    PAGE(R.string.share_page, R.string.share_page_detail, "html", "text/html"),
    SEND(R.string.share_send, R.string.share_send_detail, "csv", "text/csv"),
    CSV(R.string.share_csv, R.string.share_csv_detail, "csv", "text/csv"),
    GPX(R.string.share_gpx, R.string.share_gpx_detail, "gpx", "application/gpx+xml"),
    SAVE_CSV(R.string.share_csv, R.string.share_csv_detail, "csv", "text/csv"),
    SAVE_GPX(R.string.share_gpx, R.string.share_gpx_detail, "gpx", "application/gpx+xml"),
    PAIR_PDF(R.string.share_pdf, R.string.share_pair_pdf, "pdf", "application/pdf"),
    PAIR_PAGE(R.string.share_page, R.string.share_pair_page, "html", "text/html"),
    /** Vergleich und dazu die Berichte zu beiden Fahrten */
    FULL_PDF(R.string.share_pdf, R.string.share_full_pdf, "pdf", "application/pdf", true),
    FULL_PAGE(R.string.share_page, R.string.share_full_page, "html", "text/html", true);

    val isPdf get() = ending == "pdf"
}

/** Seite „Teilen“: erst, was sich jeder ansehen kann, dann die Datei für Nullhundert, dann die reinen Daten. pair = Bericht zu zwei Fahrten. onShare bekommt auch, ob der Streckenverlauf in den Bericht soll. Das ist bei jedem Öffnen erst einmal aus. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SharePage(padding: PaddingValues, hasTrack: Boolean, pair: Boolean, busy: ShareKind?, onShare: (ShareKind, Boolean) -> Unit) = Page(padding) {
    var place by rememberSaveable { mutableStateOf(false) }
    (if (pair) listOf(
        R.string.comparison to listOf(ShareKind.PAIR_PDF, ShareKind.PAIR_PAGE), R.string.share_full to listOf(ShareKind.FULL_PDF, ShareKind.FULL_PAGE)
    ) else listOf(
        R.string.share_view to listOf(ShareKind.LINK, ShareKind.PDF, ShareKind.PAGE), R.string.share_app to listOf(ShareKind.SEND),
        R.string.share_data to listOf(ShareKind.CSV, ShareKind.GPX), R.string.share_save to listOf(ShareKind.SAVE_CSV, ShareKind.SAVE_GPX)
    )).forEach { (title, kinds) ->
        Heading(stringResource(title))
        val shown = kinds.filter { hasTrack || it.ending != "gpx" }
        // Der Schalter steht über den Berichten, für die er gilt
        val above = if (hasTrack && title == (if (pair) R.string.share_full else R.string.share_view)) 1 else 0
        Group {
            if (above == 1) SwitchItem(stringResource(R.string.share_track), stringResource(R.string.share_track_detail), place, 0, shown.size + 1) { place = it }
            shown.forEachIndexed { i, kind ->
                SegmentedListItem(
                    onClick = { if (busy == null) onShare(kind, place) }, shapes = ListItemDefaults.segmentedShapes(i + above, shown.size + above), colors = listColors(),
                    supportingContent = { Text(stringResource(kind.detail)) },
                    trailingContent = { if (busy == kind) LoadingIndicator(Modifier.size(32.dp)) else Icon(painterResource(R.drawable.chevron_next), null) }
                ) { Text(stringResource(kind.title)) }
            }
        }
    }
    Soft(stringResource(if (pair) R.string.share_pair_place else R.string.share_place), Modifier.padding(horizontal = 4.dp))
}

object Sharing {

    /** Datei zum Weitergeben im Zwischenspeicher. Die vom letzten Mal braucht niemand mehr. */
    fun file(activity: Activity, name: String): File {
        val folder = File(activity.cacheDir, "teilen")
        folder.deleteRecursively()
        if (!folder.mkdirs()) throw IOException("Kein Platz für $name")
        return File(folder, name)
    }

    fun send(activity: Activity, file: File, kind: ShareKind, message: String?) {
        val link = FileProvider.getUriForFile(activity, "${activity.packageName}.dateien", file)
        val intent = Intent(Intent.ACTION_SEND).setType(kind.type).putExtra(Intent.EXTRA_STREAM, link).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(null, link) // sonst fehlt der Auswahl das Leserecht für die Vorschau
        if (message != null) intent.putExtra(Intent.EXTRA_TEXT, message)
        activity.startActivity(Intent.createChooser(intent, null))
    }

    /** Lässt die Seite von Android drucken, in eine Datei. Nur auf dem Hauptthread. */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun pdf(activity: Activity, html: String, target: File) {
        val view = WebView(activity)
        try {
            suspendCancellableCoroutine { next ->
                view.settings.javaScriptEnabled = true // Die Vorlage zeichnet sich selbst und lädt nichts nach
                view.settings.blockNetworkLoads = true
                view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        if (next.isActive) next.resume(Unit)
                    }
                }
                view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
            // Tausendstel Zoll. WebView rechnet sie in Punkte der Auflösung um, zeichnet aber mit 72 je Zoll. Mit mehr wären die Ränder viermal so breit.
            val margins = PrintAttributes.Margins(500, 500, 500, 500)
            val paper = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setMinMargins(margins)
                .setResolution(PrintAttributes.Resolution("pdf", "pdf", 72, 72)).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build()
            val adapter = view.createPrintDocumentAdapter(target.name)
            adapter.onStart()
            suspendCancellableCoroutine { next ->
                adapter.onLayout(null, paper, CancellationSignal(), object : PdfLayoutCallback() {
                    override fun onLayoutFinished(info: PrintDocumentInfo?, changed: Boolean) = next.resume(Unit)
                    override fun onLayoutFailed(error: CharSequence?) = next.resumeWithException(IOException("$error"))
                }, null)
            }
            ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE).use { out ->
                suspendCancellableCoroutine { next ->
                    adapter.onWrite(arrayOf(PageRange.ALL_PAGES), out, CancellationSignal(), object : PdfWriteCallback() {
                        override fun onWriteFinished(pages: Array<out PageRange>?) = next.resume(Unit)
                        override fun onWriteFailed(error: CharSequence?) = next.resumeWithException(IOException("$error"))
                    })
                }
            }
            adapter.onFinish()
        } finally {
            view.destroy()
        }
    }
}
