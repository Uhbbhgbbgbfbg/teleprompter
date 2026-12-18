package com.teleprompter.pro.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Metindeki tek bir kelime: normalize hali, hangi paragrafta, paragraf içindeki karakter konumu. */
data class ScriptWord(val norm: String, val para: Int, val off: Int)

data class Para(val text: String, val words: Int)

class Parsed(val paras: List<Para>, val words: List<ScriptWord>)

object ScriptText {
    private val tr = Locale("tr", "TR")

    fun norm(s: String): String = s.lowercase(tr).filter { it.isLetterOrDigit() }

    /** Satır satır paragraf listesi ve kelime dizini üretir (sınırsız uzunlukta metin için LazyColumn'a uygundur). */
    fun parse(text: String): Parsed {
        val paras = ArrayList<Para>()
        val words = ArrayList<ScriptWord>()
        var pi = 0
        for (raw in text.split('\n')) {
            val line = raw.trimEnd('\r')
            var count = 0
            var i = 0
            while (i < line.length) {
                if (line[i].isWhitespace()) { i++; continue }
                val st = i
                while (i < line.length && !line[i].isWhitespace()) i++
                val n = norm(line.substring(st, i))
                if (n.isNotEmpty()) {
                    words.add(ScriptWord(n, pi, st))
                    count++
                }
            }
            paras.add(Para(line, count))
            pi++
        }
        return Parsed(paras, words)
    }

    fun readingSeconds(words: Int, wpm: Int): Int =
        if (wpm <= 0) 0 else (words * 60f / wpm).roundToInt()

    fun formatTime(totalSec: Int): String {
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    /** Türkçe ekler yüzünden birebir eşleşmeyen kelimeler için gevşek karşılaştırma. */
    fun similar(a: String, b: String): Boolean {
        if (a == b) return true
        val m = minOf(a.length, b.length)
        if (m < 3) return false
        return a.commonPrefixWith(b).length >= m - 1
    }

    /**
     * Konuşulan kelimelere göre okuma konumunu ilerletir.
     * @param heard tanıyıcının o ana kadar duyduğu normalize kelimeler
     * @param cur şu an okunması beklenen sonraki kelimenin indeksi
     * @return yeni "sonraki kelime" indeksi
     */
    fun advance(heard: List<String>, cur: Int, words: List<ScriptWord>): Int {
        if (heard.isEmpty() || words.isEmpty()) return cur
        val tail = heard.takeLast(4)
        val lo = maxOf(0, cur - 3)
        val hi = minOf(words.lastIndex, cur + 40)
        var best = -1
        var bestScore = 0
        for (i in lo..hi) {
            var score = 0
            for (k in tail.indices) {
                val w = i - k
                if (w < 0) break
                if (similar(tail[tail.size - 1 - k], words[w].norm)) score++ else break
            }
            if (score > bestScore ||
                (score == bestScore && score > 0 && best >= 0 && abs(i - cur) < abs(best - cur))
            ) {
                best = i
                bestScore = score
            }
        }
        val ok = best >= 0 && (bestScore >= 2 || tail.size == 1 || words[best].norm.length >= 5)
        return if (ok) best + 1 else cur
    }
}
