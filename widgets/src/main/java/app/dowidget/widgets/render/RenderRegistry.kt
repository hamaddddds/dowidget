package app.dowidget.widgets.render

/** Main session owns this file. Each object is written by that widget's owner (round 2). */
internal object RenderRegistry {
    val all: List<RenderCase>
        get() = listOf(
            app.dowidget.widgets.krl.KrlRender.cases,
            app.dowidget.widgets.stack.TumpukRender.cases,
            app.dowidget.widgets.payung.PayungRender.cases,
            app.dowidget.widgets.tj.TjRender.cases,
            app.dowidget.widgets.makan.MakanRender.cases,
            app.dowidget.widgets.ongkos.OngkosRender.cases,
            app.dowidget.widgets.udara.UdaraRender.cases,
            app.dowidget.widgets.libur.LiburRender.cases,
            app.dowidget.widgets.gempa.GempaRender.cases,
            app.dowidget.widgets.kartu.KartuRender.cases,
        ).flatten()
}
