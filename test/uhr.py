p='android/wear/src/main/java/de/nullhundert/wear/WearActivity.kt'; s=open(p).read()
s=s.replace("    override fun onStart() {","""    override fun onResume() {
        super.onResume()
        val goals = listOf("0–50 km/h", "0–100 km/h", "80–120 km/h", "0–200 km/h", "100–0 km/h")
        val base = Card(goals = goals, goal = 1, value = "4,03", label = "Bisherige Bestzeit, 0–100", on = true, button = "Beenden")
        val steps = listOf(
            base.copy(mode = "off", title = "Messung ist aus", on = false, button = "Starten"), base.copy(mode = "ready", title = "Bereit"),
            base.copy(mode = "running", title = "Messung läuft"), base.copy(mode = "best", title = "Neuer Bestwert", value = "3,97", label = "0–100 km/h"),
            base.copy(mode = "off", title = "Messung ist aus", on = false, button = "Starten", hint = "Öffne Nullhundert auf dem Handy")
        )
        val at = intent.getIntExtra("schritt", 0)
        window.decorView.postDelayed({ phone.show(steps[at]); if (at == 2) phone.probe() }, 1500)
    }

    override fun onStart() {""")
open(p,'w').write(s)
p='android/wear/src/main/java/de/nullhundert/wear/Phone.kt'; s=open(p).read()
s=s.replace("    fun show(next: Card) {","    fun probe() { now = Now(\"74\", \"km/h\", \"2,4 s\", 0.74f) }\n\n    fun show(next: Card) {"); open(p,'w').write(s)
