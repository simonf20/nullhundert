p='android/wear/src/main/java/de/nullhundert/wear/WearActivity.kt'; s=open(p).read()
s=s.replace("    override fun onStart() {","""    override fun onResume() {
        super.onResume()
        val goals = listOf("0–50 km/h", "0–100 km/h", "80–120 km/h", "0–200 km/h", "100–0 km/h")
        val base = Card(goals = goals, goal = 1, value = "4,03", label = "Bisherige Bestzeit, 0–100", on = true, button = "Beenden")
        val steps = listOf(
            base.copy(mode = "off", title = "Messung ist aus", on = false, button = "Starten"), base.copy(mode = "ready", title = "Bereit", detail = "Handy nicht bewegen, Losfahren startet die Zeit"),
            base.copy(mode = "running", title = "Messung läuft"), base.copy(mode = "best", title = "Neuer Bestwert", value = "3,97", label = "0–100 km/h", detail = "0,06 s besser als bisher"),
            base.copy(mode = "off", title = "Messung ist aus", on = false, button = "Starten", hint = "Öffne Nullhundert auf dem Handy")
        )
        val at = intent.getIntExtra("schritt", 0)
        window.decorView.postDelayed({ phone.show(steps[at]); if (at == 1) phone.probe("0", "", "") else if (at == 2) phone.probe("74", "2,4 s", "Längs 0,82 g, quer 0,04 g") }, 1500)
    }

    override fun onStart() {""")
open(p,'w').write(s)
p='android/wear/src/main/java/de/nullhundert/wear/Phone.kt'; s=open(p).read()
s=s.replace("    fun show(next: Card) {","    fun probe(speed: String, seconds: String, forces: String) { now = Now(speed, \"km/h\", seconds, forces, 0.74f, if (speed == \"0\") listOf(\"GPS\" to 1, \"Kalib.\" to 1, \"OBD\" to -1) else emptyList(), if (speed == \"0\") Circle() else Circle(Offset(0.04f, 0.82f), listOf(-0.66f, -0.3f, -0.45f, -0.62f, -0.2f, -0.9f, 0.03f, -0.98f, 0.28f, -0.84f, 0.5f, -0.55f, 0.68f, -0.25f, 0.7f, 0.08f, 0.52f, 0.42f, 0.3f, 0.7f, 0.05f, 0.86f, -0.12f, 0.8f, -0.3f, 0.66f, -0.5f, 0.4f, -0.62f, 0.05f).chunked(2) { Offset(it[0], it[1]) }, listOf(\"0,98\", \"0,70\", \"0,62\", \"0,86\"), \"0,82\", listOf(-0.66f, -0.3f, -0.45f, -0.62f, -0.2f, -0.9f, 0.03f, -0.98f, 0.28f, -0.84f, 0.5f, -0.55f, 0.68f, -0.25f, 0.7f, 0.08f, 0.52f, 0.42f, 0.3f, 0.7f, 0.05f, 0.86f, -0.12f, 0.8f, -0.3f, 0.66f, -0.5f, 0.4f, -0.62f, 0.05f).chunked(2) { Offset(it[0], it[1]) })) }\n\n    fun show(next: Card) {"); open(p,'w').write(s)
