package ro.latimp.app.data

import androidx.core.util.AtomicFile
import java.io.IOException

/** Scriere atomică, recitită: `finishWrite` doar notează în jurnal o redenumire eșuată. Aruncă dacă [bytes] nu au ajuns pe disc; atunci rămâne versiunea veche. */
internal fun AtomicFile.save(bytes: ByteArray) {
    val out = startWrite()
    try { out.write(bytes); out.fd.sync(); finishWrite(out) } catch (e: Exception) { failWrite(out); throw e }
    if (!readFully().contentEquals(bytes)) throw IOException("not saved")
}
