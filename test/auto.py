# Nur im Testbau: legt jedes Bild fuer Android Auto mit Text ab
p='android/app/src/main/java/de/nullhundert/app/MeasureService.kt'; c=open(p).read()
a="        val state = if (started && !paused) PlaybackState.STATE_PLAYING"
assert c.count(a)==1
c=c.replace(a,"""        session.controller.metadata?.let { m ->
            val name = "auto_" + System.currentTimeMillis()
            java.io.File(filesDir, "$name.png").outputStream().use { m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)?.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
            java.io.File(filesDir, "$name.txt").writeText(title + "\\n" + detail)
        }
"""+a).replace("    // --- Anzeige im Auto ---\n","    // --- Anzeige im Auto ---\n\n    private var autoCount = 0\n",1)
open(p,'w').write(c)
# Nur im Testbau: Vor und Zurueck wie Android Auto direkt ueber die Sitzung ausloesen
c=open(p).read(); a="    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {\n"; assert c.count(a)==1
c=c.replace(a,a+"""        if (intent?.action == "TEST") {
            session.controller.transportControls.run { if (intent.getIntExtra("skip", 1) > 0) skipToNext() else skipToPrevious() }
            return START_NOT_STICKY
        }
"""); open(p,'w').write(c)
