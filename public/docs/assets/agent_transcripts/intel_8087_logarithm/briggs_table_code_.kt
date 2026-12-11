import afield.lang.emu.*
import java.util.Locale

val rows =
    (1..16).joinToString("\n") { k ->
        val factor = 1.0 + Math.scalb(1.0, -k)
        val entry = Briggs8087.tableValue(k)
        "| $k | $factor | ${"%.20f".format(Locale.ROOT, entry)} | ${(entry / Math.scalb(1.0, -k)).f6} |"
    }
markdown("table", "| k | 1 + 2^-k | ln(1 + 2^-k) | ln(1 + 2^-k) / 2^-k |\n|---|---|---|---|\n" + rows)
