package app.dowidget.data

internal object Fixtures {
    fun text(name: String): String {
        val stream = Fixtures::class.java.classLoader!!.getResourceAsStream("fixtures/$name")
            ?: error("Missing fixture $name")
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}
