package com.guilherme.heimdall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LeitorTest {
    init { Cidades.carregarLinhas(File("src/main/assets/cidades.txt").readLines(Charsets.UTF_8)) }
    private val divino get() = Cidades.buscar("Divino/MG")!!

    private fun amostra(nome: String): String? =
        javaClass.classLoader?.getResource(nome)?.let { org.jsoup.Jsoup.parse(File(it.toURI()), null).outerHtml() }

    @Test fun leRegioesReais() {
        val relatorio = StringBuilder()
        for (r in listOf("sudeste", "sul", "nordeste", "norte", "centrooeste", "nacional")) {
            val html = amostra("$r.html") ?: continue
            val l = Leitor.lerRegiao(html, nacional = r == "nacional")
            val doc = org.jsoup.Jsoup.parse(html)
            relatorio.append("== $r: ${l.size} (html ${html.length}, blocos ${doc.select("div[data-url]").size}, cc ${doc.select(".cc").size})\n")
            doc.select("div[data-url]").firstOrNull()?.let { relatorio.append("  BLOCO: " + it.outerHtml().take(800) + "\n") }
            l.take(4).forEach { relatorio.append("  $it\n") }
            relatorio.append("  jurídicos: ${l.count { Juridico.classificar(it.textoDaLista()) != null }} -> ")
            relatorio.append(l.mapNotNull { c -> Juridico.classificar(c.textoDaLista())?.let { "${c.orgao} [$it]" } }.take(15).joinToString("; "))
            relatorio.append("\n")
            File("build/leitor-relatorio.txt").writeText(relatorio.toString())
            val semCidade = l.filter { Cidades.localDe(it) == null }
            relatorio.append("  com cidade: ${l.size - semCidade.size} de ${l.size}; sem: ${semCidade.take(25).joinToString("; ") { it.orgao }}\n")
            l.filter { it.uf == "MG" || it.uf == "ES" || it.uf == "RJ" }.take(12).forEach {
                relatorio.append("  ${it.orgao} -> ${Cidades.localDe(it)} ${Cidades.localDe(it)?.let { c -> Cidades.distanciaKm(divino, c) }} km\n")
            }
            relatorio.append("  só professor: ${l.filter { Juridico.soProfessor(it) }.joinToString("; ") { it.orgao + " [" + it.cargos + "]" }}\n")
            File("build/leitor-relatorio.txt").writeText(relatorio.toString())
            if (r != "nacional") assertTrue("poucos concursos em $r: ${l.size}", l.size >= 5)
            l.forEach { assertTrue("prazo vazio: $it", it.prazo.isNotBlank() || r == "nacional") }
        }
        File("build/leitor-relatorio.txt").writeText(relatorio.toString())
        println(relatorio)
    }

    @Test fun leNoticia() {
        val rel = StringBuilder()
        for (i in 1..3) {
            val html = amostra("noticia$i.html") ?: continue
            val t = Leitor.textoNoticia(html)
            rel.append("noticia$i: ${Juridico.classificar(t)} | ${t.take(150)}\n")
            assertTrue(t.length > 200)
            assertTrue("pegou o menu junto", !t.startsWith("Pesquisar"))
        }
        File("build/noticia-texto.txt").writeText(rel.toString())
    }

    @Test fun cidades() {
        assertEquals("MG", divino.uf)
        val jf = Cidades.localDe(Concurso("u", "Prefeitura de Juiz de Fora", "MG", "Prefeitura de Juiz de Fora - MG abre concurso"))
        assertEquals("Juiz de Fora", jf?.nome)
        assertTrue(Cidades.distanciaKm(divino, jf!!) in 100..250)
        assertEquals("Guaratinguetá", Cidades.localDe(Concurso("u", "Prefeitura da Estância Turística de Guaratinguetá", "SP"))?.nome)
        assertNull(Cidades.localDe(Concurso("u", "TJSP - Tribunal de Justiça do Estado de São Paulo", "SP", "TJSP abre concursos")))
        assertNull(Cidades.localDe(Concurso("u", "Hospital X", "BA", "Hospital X - BA abre vagas para profissionais da saúde")))
    }

    @Test fun professor() {
        assertTrue(Juridico.soProfessor(Concurso("u", "IFB - Instituto Federal de Brasília", "DF", "IFB - DF abre seleção para professor substituto", cargos = "Professor substituto")))
        assertTrue(Juridico.soProfessor(Concurso("u", "Prefeitura de X", "MG", "Prefeitura de X abre processo seletivo para professores", cargos = "Vários Cargos")))
        assertTrue(Juridico.soProfessor(Concurso("u", "Prefeitura de X", "MG", "t", cargos = "Professor de Educação Básica, Professor de Educação Infantil")))
        assertTrue(!Juridico.soProfessor(Concurso("u", "Prefeitura de X", "MG", "Prefeitura abre vagas para professores e procurador", cargos = "Vários Cargos")))
        assertTrue(!Juridico.soProfessor(Concurso("u", "Prefeitura de X", "MG", "t", cargos = "Professor, Procurador Municipal")))
        assertTrue(!Juridico.soProfessor(Concurso("u", "CETESB", "SP", "CETESB abre concursos", cargos = "Vários Cargos")))
        assertNull(Juridico.classificar("Professor de Direito Penal"))
    }

    @Test fun classificaJuridico() {
        assertEquals("Advogado", Juridico.classificar("Prefeitura de X abre vaga para Advogado"))
        assertEquals("Tribunal", Juridico.classificar("TJ-SP"))
        assertEquals("Ministério Público", Juridico.classificar("MP-MG abre concurso"))
        assertEquals("Defensoria", Juridico.classificar("Defensoria Pública do Estado"))
        assertNull(Juridico.classificar("Prefeitura de Treinópolis contrata Motorista e Gari"))
        assertNull(Juridico.classificar("Câmara de Vereadores: Auxiliar de Serviços Gerais"))
        assertNull(Juridico.classificar("Prefeitura de Juiz de Fora - MG: regime jurídico estatutário, Promotor de Vendas"))
        assertEquals("Magistratura", Juridico.classificar("TJMG abre concurso para Juiz Substituto"))
        assertEquals("Procuradoria", Juridico.classificar("prova prático-profissional para procurador municipal"))
    }
}
