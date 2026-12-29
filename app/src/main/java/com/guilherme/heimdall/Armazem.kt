package com.guilherme.heimdall

import android.content.Context
import java.io.File

/** Guarda os ajustes e a lista de concursos já vistos. */
class Armazem(ctx: Context) {
    init { Cidades.carregar(ctx) }

    private val p = ctx.getSharedPreferences("heimdall", Context.MODE_PRIVATE)
    private val arq = File(ctx.filesDir, "concursos.json")

    var estado: String?
        get() = p.getString("estado", null)
        set(v) = p.edit().putString("estado", v).apply()

    var ufs: Set<String>
        get() = p.getStringSet("ufs", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("ufs", v).apply()

    /** estados que já foram lidos ao menos uma vez (os concursos deles na 1ª leitura não notificam) */
    var ufsConhecidas: Set<String>
        get() = p.getStringSet("ufsConhecidas", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("ufsConhecidas", v).apply()

    var nacional: Boolean
        get() = p.getBoolean("nacional", true)
        set(v) = p.edit().putBoolean("nacional", v).apply()

    /** "juridico" ou "todos" */
    var modo: String
        get() = p.getString("modo", "juridico")!!
        set(v) = p.edit().putString("modo", v).apply()

    var horas: Int
        get() = p.getInt("horas", 6)
        set(v) = p.edit().putInt("horas", v).apply()

    var palavras: String
        get() = p.getString("palavras", "")!!
        set(v) = p.edit().putString("palavras", v).apply()

    /** cidade do usuário, para mostrar a distância dos concursos */
    var cidadeCasa: String
        get() = p.getString("cidade", "Divino/MG")!!
        set(v) = p.edit().putString("cidade", v).apply()

    /** 0 = qualquer distância */
    var raioKm: Int
        get() = p.getInt("raio", 0)
        set(v) = p.edit().putInt("raio", v).apply()

    fun casa(): Cidade? = Cidades.buscar(cidadeCasa)

    /** Distância em linha reta até a cidade do concurso, ou null se não deu para saber a cidade. */
    fun distancia(c: Concurso, casa: Cidade? = casa()): Int? {
        val h = casa ?: return null
        val l = Cidades.localDe(c) ?: return null
        return Cidades.distanciaKm(h, l)
    }

    /** Filtros gerais: nada de vaga só de professor, e respeita a distância máxima. */
    fun passaFiltros(c: Concurso, casa: Cidade? = casa()): Boolean {
        if (Juridico.soProfessor(c)) return false
        val r = raioKm
        if (r > 0) { val d = distancia(c, casa); if (d != null && d > r) return false }
        return true
    }

    /** alertas especiais (separados por vírgula) */
    var alertas: String
        get() = p.getString("alertas", "PCMG")!!
        set(v) = p.edit().putString("alertas", v).apply()

    /** concursos abertos já avisados pelo alerta especial */
    var alertasAvisados: Set<String>
        get() = p.getStringSet("alertasAvisados", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("alertasAvisados", v).apply()

    /** alertas cujas notícias já foram lidas uma vez (as antigas não geram aviso) */
    var alertasIniciados: Set<String>
        get() = p.getStringSet("alertasIniciados", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("alertasIniciados", v).apply()

    var ultimaVerificacao: Long
        get() = p.getLong("ultima", 0)
        set(v) = p.edit().putLong("ultima", v).apply()

    var ultimoErro: String
        get() = p.getString("erro", "")!!
        set(v) = p.edit().putString("erro", v).apply()

    @Synchronized fun concursos(): MutableMap<String, Concurso> =
        (if (arq.exists()) Concurso.lista(arq.readText()) else emptyList())
            .associateBy { it.url }.toMutableMap()

    @Synchronized fun salvar(m: Map<String, Concurso>) {
        val tmp = File(arq.parentFile, "concursos.tmp")
        tmp.writeText(Concurso.texto(m.values))
        tmp.renameTo(arq)
    }

    /** O concurso interessa ao usuário? Retorna o motivo, ou null. */
    fun motivoInteresse(c: Concurso): String? {
        palavrasProprias(c)?.let { return it }
        return if (c.juridico == true) c.motivo.ifBlank { "Jurídico" } else null
    }

    fun palavrasProprias(c: Concurso): String? = Juridico.palavraPropria(c.textoDaLista(), palavras)

    fun estaNaRegiao(c: Concurso) = c.uf in ufs || (c.uf == Estados.NACIONAL && nacional)

    fun mostrar(c: Concurso, casa: Cidade? = casa()) = c.ativo && estaNaRegiao(c) && passaFiltros(c, casa)
}
