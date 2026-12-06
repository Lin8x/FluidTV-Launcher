package io.github.lin8x.fluidtv.feature

import android.os.Environment
import io.github.lin8x.fluidtv.data.STORAGE_ROOT_DEFAULT
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.Ctl
import java.io.File

/** The one folder FluidTV keeps everything in (Download/FluidTV by default). */
object Files {
    fun root(ctl: Ctl): File {
        val r = ctl.D("stRoot").s(STORAGE_ROOT_DEFAULT)
        val f = if (r.startsWith("/")) File(r) else File(Environment.getExternalStorageDirectory(), r)
        return f
    }

    fun dir(ctl: Ctl, id: String): File = File(root(ctl), ctl.D("stDir.$id").s(id)).also { runCatching { it.mkdirs() } }
}
