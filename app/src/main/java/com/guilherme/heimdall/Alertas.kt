package com.guilherme.heimdall

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale

/** Uma notícia sobre um concurso vigiado de perto (ex.: PCMG). */
data class Noticia(val termo: String, val titulo: String, val url: String, val data: Long, val fonte: String) {
    fun json(): JSONObject = JSONObject().put("t", termo).put("ti", titulo).put("u", url).put("d", data).put("f", fonte)
    companion object {
        fun de(o: JSONObject) = Noticia(o.optString("t"), o.optString("ti"), o.optString("u"), o.optLong("d"), o.optString("f"))
    }
}

/**
 * Alertas especiais: concursos que o usuário quer saber na hora, sem filtro nenhum
 * (estado, distância, jurídico). Avisa quando abrem as inscrições e quando sai notícia
 * importante (edital publicado, autorização, banca, cronograma).
 */
object Alertas {
    private const val CANAL = "especial"
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Mobile Safari/537.36"

    /** Apelidos conhecidos de alguns órgãos, para achar todas as formas de escrever. */
    private val apelidos = mapOf(
        "pcmg" to "\\bpc ?[-/]? ?mg\\b|\\bpcmg\\b|policia civil (do estado )?de minas|policia civil (de |do )?mg\\b|policia civil mineira",
        "pmmg" to "\\bpm ?[-/]? ?mg\\b|\\bpmmg\\b|policia militar (do estado )?de minas|policia militar (de |do )?mg\\b",
        "tjmg" to "\\btj ?[-/]? ?mg\\b|\\btjmg\\b|tribunal de justica (do estado )?de minas",
        "mpmg" to "\\bmp ?[-/]? ?mg\\b|\\bmpmg\\b|ministerio publico (do estado )?de minas",
        "dpmg" to "\\bdpe? ?[-/]? ?mg\\b|\\bdpmg\\b|defensoria publica (do estado )?de minas",
    )

    /** Busca usada no Google Notícias para cada apelido. */
    private val buscas = mapOf(
        "pcmg" to "PCMG OR \"PC MG\" OR \"Polícia Civil de Minas\" concurso",
    )

    /** Palavras de notícia que importa (evita avisar de cada artigo de "dicas de estudo"). */
    private val reImportante = Regex(
        "edital|inscric|autoriz|banca|cronograma|vagas|publicad|saiu|sai |lanca|abre|abert|homolog|nomea|convoca|retific|previsto|anunci|data da prova|gabarito|resultado"
    )

    fun termos(a: Armazem): List<String> =
        a.alertas.split(",").map { it.trim() }.filter { it.length >= 3 }.distinctBy { Juridico.normalizar(it) }

    fun regex(termo: String): Regex {
        val t = Juridico.normalizar(termo).replace(Regex("[^a-z0-9 ]"), "").replace(" ", "")
        val p = apelidos[t] ?: ("\\b" + Regex.escape(Juridico.normalizar(termo)) + "\\b")
        return Regex(p)
    }

    private fun limpo(s: String) = " " + Juridico.normalizar(s).replace(Regex("[^a-z0-9/ -]"), " ").replace(Regex("\\s+"), " ") + " "

    fun corresponde(texto: String, termo: String) = regex(termo).containsMatchIn(limpo(texto))

    fun importante(titulo: String) = reImportante.containsMatchIn(Juridico.normalizar(titulo))

    /** Concursos com inscrições abertas que batem com algum alerta (para o destaque no topo da lista). */
    fun abertos(a: Armazem, concursos: Collection<Concurso>): List<Pair<String, Concurso>> {
        val ts = termos(a)
        return concursos.filter { it.ativo }.flatMap { c ->
            ts.filter { corresponde(c.orgao + " " + c.titulo + " " + c.cargos, it) }.map { it to c }
        }
    }

    // ---------- leitura das fontes ----------

    /** Google Notícias (RSS): pega notícias de vários sites (Estratégia, Gran, G1, o próprio governo...). */
    fun lerGoogleNoticias(xml: String, termo: String): List<Noticia> {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.ENGLISH)
        return doc.select("item").mapNotNull { it ->
            val fonte = it.selectFirst("source")?.text()?.trim().orEmpty()
            var titulo = it.selectFirst("title")?.text()?.trim().orEmpty()
            if (fonte.isNotBlank()) titulo = titulo.removeSuffix(" - $fonte").trim()
            val link = it.selectFirst("link")?.text()?.trim().orEmpty()
            val data = try { fmt.parse(it.selectFirst("pubDate")?.text().orEmpty())?.time ?: 0 } catch (_: Exception) { 0L }
            if (titulo.isBlank() || link.isBlank()) null else Noticia(termo, titulo, link, data, fonte)
        }
    }

    /** Busca do PCI Concursos: links para notícias do próprio site. */
    fun lerPesquisaPci(html: String, termo: String): List<Noticia> {
        val doc = Jsoup.parse(html, "https://www.pciconcursos.com.br/")
        val vistos = HashSet<String>()
        return doc.select("a[href*=/noticias/]").mapNotNull { a ->
            val url = a.absUrl("href").substringBefore("#")
            val titulo = a.attr("title").ifBlank { a.text() }.trim()
            if (titulo.length < 20 || !url.matches(Regex(".*/noticias/[a-z0-9-]{12,}$")) || !vistos.add(url)) null
            else Noticia(termo, titulo, url, 0, "PCI Concursos")
        }
    }

    private fun urlGoogle(termo: String): String {
        val t = Juridico.normalizar(termo).replace(Regex("[^a-z0-9]"), "")
        val q = buscas[t] ?: "\"$termo\" concurso"
        return "https://news.google.com/rss/search?q=" + URLEncoder.encode(q, "UTF-8") + "&hl=pt-BR&gl=BR&ceid=BR:pt-419"
    }

    // ---------- memória das notícias ----------

    private fun arquivo(ctx: Context) = File(ctx.filesDir, "noticias.json")

    @Synchronized fun noticias(ctx: Context): MutableList<Noticia> = try {
        val a = JSONArray(arquivo(ctx).readText()); (0 until a.length()).map { Noticia.de(a.getJSONObject(it)) }.toMutableList()
    } catch (_: Exception) { mutableListOf() }

    @Synchronized private fun salvar(ctx: Context, l: List<Noticia>) {
        val arr = JSONArray(); l.forEach { arr.put(it.json()) }
        arquivo(ctx).writeText(arr.toString())
    }

    fun chave(titulo: String) = Juridico.normalizar(titulo).replace(Regex("[^a-z0-9]"), "").take(90)

    /**
     * Confere as notícias e os concursos abertos dos alertas especiais e avisa do que for novo.
     * @param concursos lista atual (pode ser vazia, quando só as notícias são conferidas)
     */
    fun verificar(ctx: Context, a: Armazem, concursos: Collection<Concurso>) {
        val ts = termos(a)
        if (ts.isEmpty()) return
        val agora = System.currentTimeMillis()

        // 1) inscrições abertas: o aviso mais forte, uma vez por concurso
        val jaAvisados = a.alertasAvisados.toMutableSet()
        for ((termo, c) in abertos(a, concursos)) {
            if (!jaAvisados.add(c.url)) continue
            notificar(
                ctx, c.url.hashCode(), "🚨 $termo: inscrições abertas!",
                listOf(c.orgao, c.vagas, c.cargos, Verificador.prazoLegivel(c.prazo)).filter { it.isNotBlank() }.joinToString("\n"),
                c.url,
            )
        }
        a.alertasAvisados = jaAvisados

        // 2) notícias
        val guardadas = noticias(ctx)
        val conhecidas = guardadas.map { chave(it.titulo) }.toMutableSet()
        val urls = guardadas.map { it.url }.toMutableSet()
        val iniciados = a.alertasIniciados.toMutableSet()
        val avisar = ArrayList<Noticia>()
        for (termo in ts) {
            val achadas = ArrayList<Noticia>()
            try {
                val xml = Jsoup.connect(urlGoogle(termo)).userAgent(UA).ignoreContentType(true).timeout(25_000).execute().body()
                achadas += lerGoogleNoticias(xml, termo)
            } catch (_: Exception) { }
            try {
                val html = Jsoup.connect("https://www.pciconcursos.com.br/pesquisa/?p=" + URLEncoder.encode(termo, "UTF-8"))
                    .userAgent(UA).timeout(25_000).execute().body()
                achadas += lerPesquisaPci(html, termo)
            } catch (_: Exception) { }
            val chaveTermo = Juridico.normalizar(termo)
            val primeiraVez = chaveTermo !in iniciados
            for (n in achadas) {
                if (!corresponde(n.titulo, termo)) continue
                val k = chave(n.titulo)
                if (k in conhecidas || n.url in urls) continue
                conhecidas += k; urls += n.url
                val nova = n.copy(data = if (n.data > 0) n.data else agora)
                guardadas += nova
                // na primeira leitura só guarda; depois avisa do que for recente e importante
                val recente = agora - nova.data < 3L * 86_400_000
                if (!primeiraVez && recente && importante(n.titulo)) avisar += nova
            }
            if (achadas.isNotEmpty()) iniciados += chaveTermo
        }
        a.alertasIniciados = iniciados
        guardadas.sortByDescending { it.data }
        salvar(ctx, guardadas.groupBy { it.termo }.values.flatMap { it.take(40) })

        if (avisar.size > 3) {
            notificar(ctx, ("noticias" + agora).hashCode(), "📣 ${avisar.size} notícias sobre ${avisar.map { it.termo }.distinct().joinToString()}",
                avisar.take(5).joinToString("\n") { "• " + it.titulo }, null)
        } else for (n in avisar) {
            notificar(ctx, n.url.hashCode(), "📣 Novidade: ${n.termo}", n.titulo + if (n.fonte.isNotBlank()) "\n(${n.fonte})" else "", n.url)
        }
    }

    fun criarCanal(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CANAL, "Alertas especiais", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Avisos fortes dos concursos que você marcou (ex.: PCMG)"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 800)
                    enableLights(true); lightColor = 0xFFD4A84B.toInt()
                }
            )
        }
    }

    private fun notificar(ctx: Context, id: Int, titulo: String, texto: String, url: String?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        criarCanal(ctx)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val intent = if (url != null) Intent(Intent.ACTION_VIEW, Uri.parse(url))
        else Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            NotificationManagerCompat.from(ctx).notify(
                id, NotificationCompat.Builder(ctx, CANAL)
                    .setSmallIcon(R.drawable.ic_notif)
                    .setColor(0xFFD4A84B.toInt())
                    .setContentTitle(titulo)
                    .setContentText(texto.lineSequence().first())
                    .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setVibrate(longArrayOf(0, 400, 200, 400, 200, 800))
                    .setContentIntent(PendingIntent.getActivity(ctx, id, intent, flags))
                    .setAutoCancel(true).build()
            )
        } catch (_: SecurityException) { }
    }
}
