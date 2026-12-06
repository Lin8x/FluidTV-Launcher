package io.github.lin8x.fluidtv

import android.app.Application
import io.github.lin8x.fluidtv.data.AppRepo
import io.github.lin8x.fluidtv.data.Store
import io.github.lin8x.fluidtv.feature.Live
import io.github.lin8x.fluidtv.ui.Ctl

class FluidApp : Application() {
    lateinit var repo: AppRepo; private set
    lateinit var store: Store; private set
    lateinit var ctl: Ctl; private set
    lateinit var live: Live; private set

    override fun onCreate() {
        super.onCreate()
        app = this
        store = Store(this)
        repo = AppRepo(this)
        ctl = Ctl(this, repo, store)
        live = Live(this, ctl)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Low-RAM boxes: drop decoded artwork first, it reloads as tiles come back on screen.
        if (level >= TRIM_MEMORY_RUNNING_LOW) repo.clearArt()
    }

    companion object { lateinit var app: FluidApp; private set }
}
