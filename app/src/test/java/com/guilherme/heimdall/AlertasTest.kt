package com.guilherme.heimdall

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AlertasTest {
    private fun amostra(nome: String): String? =
        javaClass.classLoader?.getResource(nome)?.let { File(it.toURI()).readText(Charsets.UTF_8) }

    @Test fun reconhecePcmg() {
        listOf(
            "Concurso PCMG 2026: edital publicado", "Edital PC MG sai em janeiro", "PC-MG abre 300 vagas",
            "Polícia Civil de Minas Gerais divulga edital", "Concurso Polícia Civil MG: banca definida",
            "PCMG - Polícia Civil do Estado de Minas Gerais",
        ).forEach { assertTrue(it, Alertas.corresponde(it, "PCMG")) }
        listOf("PMMG abre 90 vagas", "Polícia Civil de SP abre concurso", "PC-SP edital", "TJMG escrevente")
            .forEach { assertFalse(it, Alertas.corresponde(it, "PCMG")) }
        assertTrue(Alertas.corresponde("Concurso TJMG: edital", "tjmg"))
        assertTrue(Alertas.corresponde("Receita Federal abre edital", "Receita Federal"))
    }

    @Test fun importante() {
        assertTrue(Alertas.importante("Concurso PCMG: edital publicado com 400 vagas"))
        assertTrue(Alertas.importante("PCMG: banca definida"))
        assertFalse(Alertas.importante("5 dicas para estudar para a PCMG"))
    }

    @Test fun leFontesReais() {
        val rel = StringBuilder()
        amostra("google-pcmg.xml")?.let { xml ->
            val l = Alertas.lerGoogleNoticias(xml, "PCMG")
            rel.append("google: ${l.size}, batem: ${l.count { Alertas.corresponde(it.titulo, "PCMG") }}\n")
            l.take(12).forEach { rel.append("  ${it.data} | ${it.fonte} | ${it.titulo} | importante=${Alertas.importante(it.titulo)}\n") }
            assertTrue("google vazio (${xml.take(200)})", l.isNotEmpty())
        }
        amostra("pesquisa-pcmg.html")?.let { html ->
            val l = Alertas.lerPesquisaPci(html, "PCMG")
            rel.append("pci: ${l.size}, batem: ${l.count { Alertas.corresponde(it.titulo, "PCMG") }}\n")
            l.filter { Alertas.corresponde(it.titulo, "PCMG") }.take(12).forEach { rel.append("  ${it.titulo} | ${it.url}\n") }
        }
        File("build/alertas-relatorio.txt").writeText(rel.toString())
    }
}
