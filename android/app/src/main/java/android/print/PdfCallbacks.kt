// Android lässt diese beiden Klassen nur aus dem eigenen Paket heraus erweitern, siehe https://stackoverflow.com/questions/44553592
package android.print

abstract class PdfLayoutCallback : PrintDocumentAdapter.LayoutResultCallback()
abstract class PdfWriteCallback : PrintDocumentAdapter.WriteResultCallback()
