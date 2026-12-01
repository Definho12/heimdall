package com.guilherme.heimdall

import android.content.Context
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class Cidade(val uf: String, val nome: String, val lat: Double, val lon: Double, val capital: Boolean) {
    val chave = Juridico.normalizar(nome)
    override fun toString() = "$nome/$uf"
}

/** Lista de municípios (IBGE) com coordenadas, para calcular a distância até a cidade do usuário. */
object Cidades {
    @Volatile private var todas: List<Cidade> = emptyList()
    private var porUf: Map<String, List<Cidade>> = emptyMap()

    fun carregar(ctx: Context) {
        if (todas.isNotEmpty()) return
        carregarLinhas(ctx.assets.open("cidades.txt").bufferedReader(Charsets.UTF_8).readLines())
    }

    @Synchronized fun carregarLinhas(linhas: List<String>) {
        if (todas.isNotEmpty()) return
        val l = linhas.mapNotNull { s ->
            val p = s.split(";")
            if (p.size < 5) null else Cidade(p[0], p[1], p[2].toDouble(), p[3].toDouble(), p[4] == "1")
        }
        // nomes maiores primeiro, para "São João del Rei" ganhar de "São João"
        porUf = l.groupBy { it.uf }.mapValues { (_, v) -> v.sortedByDescending { it.chave.length } }
        todas = l
    }

    /** Acha a cidade digitada pelo usuário (ex.: "Divino", "divino mg", "Divino/MG"). */
    fun buscar(texto: String): Cidade? {
        val t = Juridico.normalizar(texto).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (t.isEmpty()) return null
        val ufDigitada = t.split(" ").lastOrNull()?.uppercase()?.takeIf { it.length == 2 && it in Estados.nomes }
        val nome = if (ufDigitada != null) t.removeSuffix(ufDigitada.lowercase()).trim() else t
        val candidatas = todas.filter { Juridico.normalizar(it.nome).replace("-", " ").replace("'", " ") == nome }
        return candidatas.firstOrNull { it.uf == ufDigitada } ?: candidatas.firstOrNull { it.uf == "MG" } ?: candidatas.firstOrNull()
    }

    /** Órgãos do estado inteiro (Tribunal de Justiça, Polícia Civil...) não têm uma cidade só. */
    private val reEstadual = Regex("\\bdo estado\\b|\\bestadual\\b|\\bregiao\\b|\\bregional\\b")

    /** Descobre em que cidade fica o concurso, pelo nome do órgão e pela manchete. */
    fun localDe(c: Concurso): Cidade? {
        if (c.uf !in Estados.nomes) return null
        val lista = porUf[c.uf] ?: return null
        // da manchete só vale o começo ("Prefeitura de X - MG"), não o resto ("vagas na saúde")
        val inicioTitulo = c.titulo.split(Regex("(?i)\\s(-\\s[A-Z]{2}\\b|abre|abrem|reabre|retifica|prorroga|divulga|publica|lança|:)")).first()
        for (texto in listOf(c.orgao, inicioTitulo)) {
            val t = " " + Juridico.normalizar(texto).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ") + " "
            if (reEstadual.containsMatchIn(t)) continue
            for (cid in lista) {
                val n = cid.chave.replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ")
                if (n.length < 3) continue
                // exige "de/do/da/dos/das/em" antes do nome, para não confundir com palavras comuns
                if (Regex(" (de|do|da|dos|das|em) ${Regex.escape(n)} ").containsMatchIn(t)) return cid
            }
        }
        return null
    }

    fun distanciaKm(a: Cidade, b: Cidade): Int {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat); val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return (2 * r * asin(sqrt(h))).roundToInt()
    }
}
