package de.madworld.ekg

import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * EDF+ (European Data Format Plus) Tagesdateien: eine Datei pro Kalendertag (Ortszeit), neue Datei ab 0 Uhr.
 *
 * Aufbau: Datensatz = 1 Sekunde. Kanal 1 "ECG" 128 Werte/s (int16, Chip-Counts 1:1, begrenzt auf +-32767),
 * Kanal 2 "EDF Annotations" (Zeitmarken, Ereignisse, Luecken). Weil Aufnahmen Luecken haben duerfen, ist es EDF+D
 * (nicht fortlaufend): jeder Datensatz traegt seine eigene Startzeit. Die Anzahl der Datensaetze im Kopf wird nach
 * jedem Datensatz nachgetragen, die Datei ist also jederzeit gueltig (auch nach App-Absturz).
 *
 * Millivolt: NOMINAL aus den Chip-Einstellungen (Referenz 1,000 V, Verstaerkung 20 V/V, 18 Bit):
 * 1 Count = 1 V / (2^17 * 20) = 0,38147 uV. GESCHAETZT, NICHT KALIBRIERT, kein Medizinprodukt.
 */
class EdfDay(private val dir: File, private val zone: TimeZone = TimeZone.getDefault()) {
    companion object {
        const val FS = 128
        const val ANN_SAMPLES = 128                       // 256 Byte fuer Annotationen je Datensatz
        const val NS = 2
        const val HDR = 256 + NS * 256
        const val REC_BYTES = FS * 2 + ANN_SAMPLES * 2
        const val UV_PER_COUNT = 1_000_000.0 / (131072.0 * 20.0)   // 0,38147 uV
        const val PHYS_MIN = "-12.5000"                           // -32768 * 0,38147 uV in mV
        const val PHYS_MAX = "12.4996"                            //  32767 * 0,38147 uV in mV
        val SAFE_NOTE = "Millivolt nominal, nicht kalibriert"

        fun pad(s: String, n: Int): String = if (s.length >= n) s.substring(0, n) else s + " ".repeat(n - s.length)
    }

    private var raf: RandomAccessFile? = null
    private var fileStartMs = 0L           // Startzeit der Datei (auf ganze Sekunde abgerundet)
    private var dayKey = ""
    private var nRec = 0
    private var anchorMs = 0L              // Zeit des ersten Samples der laufenden Strecke
    private var anchorN = 0L               // Samples seit Anker
    private var buf = ShortArray(FS)
    private var bn = 0
    private var last = 0
    private val notes = ArrayList<Pair<Long, String>>()
    private var recStartMs = 0L
    val files = ArrayList<File>()

    private fun dayOf(ms: Long): String {
        val f = SimpleDateFormat("yyyyMMdd", Locale.US)
        f.timeZone = zone
        return f.format(Date(ms))
    }

    /** Neue Strecke beginnen (Aufnahmestart oder nach Luecke). */
    @Synchronized
    fun begin(tMs: Long) {
        flushPartial()
        anchorMs = tMs
        anchorN = 0
        bn = 0
        recStartMs = tMs
    }

    @Synchronized
    fun add(v: Int) {
        last = v
        buf[bn++] = (if (v > 32767) 32767 else if (v < -32768) -32768 else v).toShort()
        anchorN++
        if (bn == FS) writeRecord(FS)
    }

    /** Markierung (Ereignis, Alarm, Meldung). */
    @Synchronized
    fun annot(tMs: Long, text: String) {
        if (notes.size < 200) notes.add(Pair(tMs, text))
    }

    /** Strecke beenden: angefangenen Datensatz mit dem letzten Wert auffuellen und schliessen. */
    @Synchronized
    fun end() {
        flushPartial()
        try { raf?.close() } catch (_: Exception) {}
        raf = null
    }

    private fun flushPartial() {
        if (bn > 0) {
            val n = bn
            while (bn < FS) buf[bn++] = last.coerceIn(-32768, 32767).toShort()
            // Auffuellung merken, damit sie im Bericht nicht als Messung gilt
            notes.add(Pair(recStartMs, "Datensatz endet nach $n von $FS Werten, Rest aufgefuellt"))
            writeRecord(n)
        }
    }

    private fun writeRecord(count: Int) {
        try {
            val tRec = anchorMs + (anchorN - count) * 1000L / FS
            recStartMs = anchorMs + anchorN * 1000L / FS
            val day = dayOf(tRec)
            if (raf == null || day != dayKey) openDay(tRec, day)
            val r = raf ?: return
            val bb = java.nio.ByteBuffer.allocate(REC_BYTES).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until FS) bb.putShort(buf[i])
            val ann = java.io.ByteArrayOutputStream()
            fun tal(ms: Long, text: String?) {
                val off = ms - fileStartMs
                val s = (if (off < 0) "-" else "+") + Math.abs(off / 1000) + "." + String.format(Locale.US, "%03d", Math.abs(off % 1000))
                ann.write(s.toByteArray(Charsets.US_ASCII)); ann.write(0x14)
                if (text != null) ann.write(text.toByteArray(Charsets.UTF_8))
                ann.write(0x14); ann.write(0)
            }
            tal(tRec, null)                                 // Zeitmarke des Datensatzes (Pflicht, immer zuerst)
            val it = notes.iterator()
            while (it.hasNext()) {
                val (t, text) = it.next()
                val clean = text.filter { it.code >= 32 && it.code != 0x14 && it.code != 0x15 }.take(60)
                val probe = java.io.ByteArrayOutputStream()
                probe.write(clean.toByteArray(Charsets.UTF_8))
                if (ann.size() + probe.size() + 16 > ANN_SAMPLES * 2) break      // passt nicht mehr: naechster Datensatz
                tal(t, clean)
                it.remove()
            }
            val a = ann.toByteArray()
            bb.put(a)
            r.seek(HDR.toLong() + nRec.toLong() * REC_BYTES)
            r.write(bb.array())
            nRec++
            r.seek(236)
            r.write(pad(nRec.toString(), 8).toByteArray(Charsets.US_ASCII))
        } catch (_: Exception) {
        }
        bn = 0
    }

    private fun openDay(tMs: Long, day: String) {
        try { raf?.close() } catch (_: Exception) {}
        dir.mkdirs()
        val f = File(dir, "EKG_$day.edf")
        if (f.exists() && f.length() >= HDR && (f.length() - HDR) % REC_BYTES == 0L) {
            // Datei dieses Tages weiterfuehren
            val r = RandomAccessFile(f, "rw")
            val h = ByteArray(HDR)
            r.readFully(h)
            val st = parseStart(String(h, 168, 16, Charsets.US_ASCII))
            if (st != null) {
                fileStartMs = st
                nRec = ((f.length() - HDR) / REC_BYTES).toInt()
                raf = r
                dayKey = day
                if (!files.contains(f)) files.add(f)
                return
            }
            r.close()
            f.renameTo(File(dir, "EKG_${day}_unlesbar_${System.currentTimeMillis()}.edf"))
        }
        fileStartMs = tMs - tMs % 1000
        val r = RandomAccessFile(f, "rw")
        r.setLength(0)
        r.write(header(fileStartMs, day))
        raf = r
        dayKey = day
        nRec = 0
        if (!files.contains(f)) files.add(f)
    }

    private fun parseStart(s: String): Long? {
        return try {
            val f = SimpleDateFormat("dd.MM.yyHH.mm.ss", Locale.US)
            f.timeZone = zone
            f.parse(s)?.time
        } catch (e: Exception) {
            null
        }
    }

    private fun header(startMs: Long, day: String): ByteArray {
        val d = SimpleDateFormat("dd.MM.yy", Locale.US).also { it.timeZone = zone }.format(Date(startMs))
        val t = SimpleDateFormat("HH.mm.ss", Locale.US).also { it.timeZone = zone }.format(Date(startMs))
        val mon = arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
        val cal = java.util.Calendar.getInstance(zone).also { it.timeInMillis = startMs }
        val sd = String.format(Locale.US, "%02d-%s-%04d", cal.get(java.util.Calendar.DAY_OF_MONTH), mon[cal.get(java.util.Calendar.MONTH)], cal.get(java.util.Calendar.YEAR))
        val sb = StringBuilder()
        sb.append(pad("0", 8))
        sb.append(pad("X X X X", 80))
        sb.append(pad("Startdate $sd X MadWorldLab73 EKG-Monitor (Bastelgeraet, kein Medizinprodukt; $SAFE_NOTE)", 80))
        sb.append(d).append(t)                                 // 168..183
        sb.append(pad(HDR.toString(), 8))
        sb.append(pad("EDF+D", 44))
        sb.append(pad("-1", 8))                                // wird nach jedem Datensatz ueberschrieben (Offset 236)
        sb.append(pad("1", 8))
        sb.append(pad(NS.toString(), 4))
        // je Feld erst alle Signale
        sb.append(pad("ECG", 16)).append(pad("EDF Annotations", 16))
        sb.append(pad("MAX30003 ECGP-ECGN", 80)).append(pad("", 80))
        sb.append(pad("mV", 8)).append(pad("", 8))
        sb.append(pad(PHYS_MIN, 8)).append(pad("-1", 8))
        sb.append(pad(PHYS_MAX, 8)).append(pad("1", 8))
        sb.append(pad("-32768", 8)).append(pad("-32768", 8))
        sb.append(pad("32767", 8)).append(pad("32767", 8))
        sb.append(pad("HP:0.5Hz LP:40Hz; nominal 0.38147uV/Count, nicht kalibriert", 80)).append(pad("", 80))
        sb.append(pad(FS.toString(), 8)).append(pad(ANN_SAMPLES.toString(), 8))
        sb.append(pad("", 32)).append(pad("", 32))
        return sb.toString().toByteArray(Charsets.US_ASCII)
    }
}

/** Alle EDF+-Tagesdateien in eine (unverschluesselte) ZIP packen. */
object EdfZip {
    fun pack(files: List<File>, out: java.io.OutputStream, readme: String) {
        ZipOutputStream(out).use { z ->
            z.setLevel(9)
            z.putNextEntry(ZipEntry("LIESMICH.txt"))
            z.write(readme.toByteArray(Charsets.UTF_8))
            z.closeEntry()
            for (f in files.sortedBy { it.name }) {
                z.putNextEntry(ZipEntry(f.name))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
    }
}
