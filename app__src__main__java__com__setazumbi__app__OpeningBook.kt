package com.setazumbi.app

/**
 * Etapa 9b: livro de aberturas. Hoje tem a Abertura Francesa (para quem joga de PRETAS contra 1.e4: 1...e6 e ...d5)
 * e a Abertura Italiana (para quem joga de BRANCAS: 1.e4 e5 2.Cf3 Cc6 3.Bc4).
 * Quando a posicao esta no livro e e a vez do usuario, a seta sai na hora (sem esperar o Stockfish). Fora do livro, o motor assume.
 * O livro e uma lista de linhas em UCI (roque = lance do rei: e1g1, e8g8, e1c1, e8c8). Cada linha diz de que lado ela e
 * ("B" = brancas, "P" = pretas): so os lances DESSE lado viram resposta do livro; os do outro lado sao as jogadas do adversario que o livro espera.
 * Na primeira vez as linhas sao jogadas no tabuleiro das regras; qualquer lance ilegal corta a linha ali (nunca vira seta errada).
 * Chave de cada posicao = tabuleiro + vez + roque (Analyzer.keyOf), entao transposicoes tambem funcionam.
 */
object OpeningBook {
    private class Entry(val name: String) {
        val moves = ArrayList<String>()
    }

    // nome, lado de quem usa a linha (B ou P), lances em UCI desde a posicao inicial
    private val LINES = arrayOf(
        arrayOf("Abertura Francesa - Classica (3.Cc3 Cf6)", "P", "e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4 e8g8 g1f3 c7c5 d1d2 b8c6 e1c1 a7a6"),
        arrayOf("Abertura Francesa - Classica (4.e5)", "P", "e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 e4e5 f6d7 f2f4 c7c5 g1f3 b8c6 c1e3 c5d4 f3d4 f8c5 d1d2 e8g8 e1c1 a7a6"),
        arrayOf("Abertura Francesa - Winawer", "P", "e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7 d1g4 d8c7 g4g7 h8g8 g7h7 c5d4 g1e2 b8c6 f2f4 c8d7"),
        arrayOf("Abertura Francesa - Winawer (7.Cf3)", "P", "e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7 g1f3 d8c7 f1d3 b8c6 e1g1 c8d7"),
        arrayOf("Abertura Francesa - Winawer (troca)", "P", "e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4d5 e6d5 f1d3 b8c6 g1e2 g8e7 e1g1 c8g4"),
        arrayOf("Abertura Francesa - Classica (Burn)", "P", "e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 d5e4 c3e4 f8e7 g5f6 g7f6"),
        arrayOf("Abertura Francesa - Rubinstein", "P", "e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6 d7f6 f1d3 c7c5 d4c5 f8c5 d1e2 e8g8"),
        arrayOf("Abertura Francesa - Tarrasch (3...Cf6)", "P", "e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3 c7c5 c2c3 b8c6 g1e2 c5d4 c3d4 f7f6 e5f6 d7f6 e1g1 f8d6 d2f3 e8g8"),
        arrayOf("Abertura Francesa - Tarrasch (3...c5)", "P", "e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5 e6d5 g1f3 b8c6 f1b5 f8d6 d4c5 d6c5 e1g1 g8e7"),
        arrayOf("Abertura Francesa - Troca", "P", "e2e4 e7e6 d2d4 d7d5 e4d5 e6d5 g1f3 g8f6 f1d3 f8d6 e1g1 e8g8 c1g5 c8g4 b1d2 b8d7 c2c3 c7c6"),
        arrayOf("Abertura Francesa - Avanco", "P", "e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 a2a3 c5c4 b1d2 c8d7"),
        arrayOf("Abertura Francesa - Avanco (outra 6a jogada)", "P", "e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 f1e2 c5d4 c3d4 g8e7 b1c3 e7f5"),
        arrayOf("Abertura Francesa - contra 2.d3 (ataque indiano)", "P", "e2e4 e7e6 d2d3 d7d5 b1d2 g8f6 g1f3 c7c5 g2g3 b8c6 f1g2 f8e7 e1g1 e8g8 e4e5 f6d7 f1e1 b7b5"),
        arrayOf("Abertura Francesa - contra 2.Cf3 (troca)", "P", "e2e4 e7e6 g1f3 d7d5 e4d5 e6d5 d2d4 g8f6 f1d3 f8d6 e1g1 e8g8 c1g5 c8g4"),
        arrayOf("Abertura Francesa - contra 2.Cf3 3.d3", "P", "e2e4 e7e6 g1f3 d7d5 d2d3 g8f6 b1d2 c7c5 g2g3 b8c6 f1g2 f8e7 e1g1 e8g8"),
        arrayOf("Abertura Italiana - Giuoco Pianissimo", "B", "e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7 h2h3 h7h6 b1d2 f8e8 d2f1 c8e6"),
        arrayOf("Abertura Italiana - Giuoco Piano (5.d4)", "B", "e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2 d7d5 e4d5 f6d5 d1b3 c6e7 e1g1 e8g8"),
        arrayOf("Abertura Italiana - Dois Cavalos (4.d3 Bc5)", "B", "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8c5 c2c3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7 h2h3 h7h6"),
        arrayOf("Abertura Italiana - Dois Cavalos (4.d3 Be7)", "B", "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8e7 e1g1 e8g8 f1e1 d7d6 c2c3 a7a6"),
        arrayOf("Abertura Italiana - contra 3...Be7", "B", "e2e4 e7e5 g1f3 b8c6 f1c4 f8e7 d2d3 g8f6 e1g1 e8g8 f1e1 d7d6 c2c3 a7a6")
    )

    // Linhas so do TREINO (nao entram na seta rapida do painel). Escritas de memoria: conferir a teoria.
    private val TRAIN_LINES = arrayOf(
        arrayOf("Abertura Espanhola (Ruy López) - Fechada (Breyer)", "B", "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6b8 d2d4 b8d7"),
        arrayOf("Abertura Espanhola (Ruy López) - Fechada (Chigorin)", "B", "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6a5 b3c2 c7c5 d2d4 d8c7"),
        arrayOf("Abertura Espanhola (Ruy López) - Troca", "B", "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6 d2d4 c8g4 d4e5 d8d1 f1d1 f6e5"),
        arrayOf("Abertura Espanhola (Ruy López) - Berlim", "B", "e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6 b5c6 d7c6 d4e5 d6f5 d1d8 e8d8"),
        arrayOf("Gambito da Dama - Declinado (Ortodoxa)", "B", "d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1 c7c6 f1d3 d5c4 d3c4 f6d5 g5e7 d8e7"),
        arrayOf("Gambito da Dama - Declinado (Troca)", "B", "d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8 f1d3 b8d7 g1f3 f8e8 d1c2 d7f8"),
        arrayOf("Gambito da Dama - Aceito", "B", "d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6 d1e2 b7b5 c4b3 c8b7 f1d1 b8d7"),
        arrayOf("Gambito da Dama - Eslava", "B", "d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5 e2e3 e7e6 f1c4 f8b4 e1g1 b8d7"),
        arrayOf("Abertura Siciliana - Najdorf (6.Be3)", "P", "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3 f8e7 d1d2 e8g8 e1c1 b8d7"),
        arrayOf("Abertura Siciliana - Najdorf (6.Bg5)", "P", "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5 e7e6 f2f4 f8e7 d1f3 d8c7 e1c1 b8d7"),
        arrayOf("Abertura Siciliana - Dragão", "P", "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2 b8c6 f1c4 c8d7 e1c1 a8c8 c4b3 c6e5"),
        arrayOf("Abertura Siciliana - Sveshnikov", "P", "e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6 c1g5 a7a6 b5a3 b7b5 c3d5 f8e7"),
        arrayOf("Abertura Siciliana - contra Alapin (2.c3)", "P", "e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4 c5d4 c3d4 d7d6 g1f3 b8c6 f1c4 d5b6"),
        arrayOf("Abertura Caro-Kann - Clássica", "P", "e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3 b8d7 h4h5 g6h7 f1d3 h7d3 d1d3 e7e6"),
        arrayOf("Abertura Caro-Kann - Avanço", "P", "e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6 f1e2 c6c5 c1e3 c5d4 f3d4 g8e7"),
        arrayOf("Abertura Caro-Kann - Panov", "P", "e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3 f8e7 c4d5 f6d5 f1d3 b8c6 e1g1 e8g8"),
        arrayOf("Abertura Caro-Kann - Troca", "P", "e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3 b8c6 c2c3 g8f6 c1f4 c8g4 d1b3 d8d7"),
        arrayOf("Abertura Caro-Kann - contra 2.Cc3", "P", "e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 f3e5 g6h7")
    )

    // Etapa 7: linhas da Abertura Italiana (nome, lances em UCI) para o treino
    fun italianLines(): List<Array<String>> {
        val out = ArrayList<Array<String>>()
        for (l in LINES) {
            if (l[1] == "B" && l[0].startsWith("Abertura Italiana")) out.add(arrayOf(l[0], l[2]))
        }
        return out
    }

    // Treino: nomes das aberturas (familias) de um lado ("B" ou "P"), na ordem do livro
    fun trainOpenings(side: String): List<String> {
        val out = ArrayList<String>()
        for (l in LINES + TRAIN_LINES) {
            if (l[1] != side) continue
            val fam = l[0].substringBefore(" - ")
            if (!out.contains(fam)) out.add(fam)
        }
        return out
    }

    // Treino: linhas (nome, lances em UCI) de uma abertura de um lado
    fun trainLines(side: String, opening: String): List<Array<String>> {
        val out = ArrayList<Array<String>>()
        for (l in LINES + TRAIN_LINES) {
            if (l[1] == side && l[0].substringBefore(" - ") == opening) out.add(arrayOf(l[0], l[2]))
        }
        return out
    }

    // Treino: frase curta sobre o lance. Chave = lances jogados ate o lance explicado (UCI, desde a posicao inicial).
    private val IDEAS = arrayOf(
        arrayOf("e2e4", "1.e4: ocupa o centro e abre caminho para o bispo e a dama."),
        arrayOf("e2e4 e7e5", "1...e5: as pretas respondem com o mesmo plano, ocupando o centro."),
        arrayOf("e2e4 e7e5 g1f3", "2.Cf3: desenvolve o cavalo e ataca o peão de e5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6", "2...Cc6: defende e5 e desenvolve uma peça."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4", "3.Bc4: o bispo mira f7, o ponto mais fraco das pretas."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5", "3...Bc5: Giuoco Piano; o bispo preto também ocupa a diagonal e mira f2."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3", "4.c3: prepara d4 para montar um centro forte de peões."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6", "4...Cf6: desenvolve o cavalo e ataca o peão de e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3", "5.d3: jogo calmo; protege e4 e prepara o desenvolvimento."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6", "5...d6: protege e5 e abre a diagonal do bispo de c8."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1", "6.O-O: roque; rei em segurança e torre pronta para o centro."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8", "6...O-O: as pretas também rocam."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1", "7.Te1: a torre reforça o peão de e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6", "7...a6: prepara a retirada do bispo para a7."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3", "8.Bb3: o bispo sai do alcance de ...b5 e continua mirando f7."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7", "8...Ba7: o bispo se refugia e segue mirando f2."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7 h2h3", "9.h3: tira a casa g4 do bispo preto, evitando ...Bg4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7 h2h3 h7h6", "9...h6: as pretas fazem o mesmo contra Bg5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7 h2h3 h7h6 b1d2", "10.Cbd2: reorganiza o cavalo, rumo a f1 e g3."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7 h2h3 h7h6 b1d2 f8e8", "10...Te8: a torre reforça e5 e pressiona e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7 h2h3 h7h6 b1d2 f8e8 d2f1", "11.Cf1: o cavalo vai para g3 ou e3."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 c4b3 c5a7 h2h3 h7h6 b1d2 f8e8 d2f1 c8e6", "11...Be6: desenvolve a última peça menor e disputa o bispo de b3."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4", "5.d4: abre o centro de uma vez, buscando a iniciativa."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4", "5...exd4: as pretas capturam o peão."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4", "6.cxd4: recaptura e ataca o bispo de c5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4", "6...Bb4+: xeque que obriga as brancas a reagir."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2", "7.Bd2: bloqueia o xeque e propõe a troca de bispos."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2", "7...Bxd2+: troca de bispos."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2", "8.Cbxd2: recaptura desenvolvendo o cavalo."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2 d7d5", "8...d5: lance de equilíbrio; as pretas abrem o jogo e atacam e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2 d7d5 e4d5", "9.exd5: abre a coluna e e ganha espaço."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2 d7d5 e4d5 f6d5", "9...Cxd5: recaptura e centraliza o cavalo."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2 d7d5 e4d5 f6d5 d1b3", "10.Db3: ataca o cavalo de d5 e o peão de b7."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2 d7d5 e4d5 f6d5 d1b3 c6e7", "10...Ce7: defende o cavalo de d5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2 d7d5 e4d5 f6d5 d1b3 c6e7 e1g1", "11.O-O: rei em segurança."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 c1d2 b4d2 b1d2 d7d5 e4d5 f6d5 d1b3 c6e7 e1g1 e8g8", "11...O-O: as pretas também rocam, com jogo igual."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6", "3...Cf6: Dois Cavalos; as pretas contra-atacam o peão de e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3", "4.d3: lance sólido; protege e4 e abre o bispo de c1."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8c5", "4...Bc5: o bispo ativo mira f2."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8c5 c2c3", "5.c3: prepara d4 e dá a casa b3 ao bispo."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8c5 c2c3 d7d6", "5...d6: protege o peão de e5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8e7", "4...Be7: posição sólida; o bispo prepara o roque."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8e7 e1g1", "5.O-O: rei em segurança."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8e7 e1g1 e8g8", "5...O-O: as pretas também rocam."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8e7", "3...Be7: defesa sólida, que evita complicações."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8e7 d2d3", "4.d3: plano calmo; protege e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8e7 d2d3 g8f6", "4...Cf6: desenvolve e ataca o peão de e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1c4 f8e7 d2d3 g8f6 e1g1", "5.O-O: roque."),
        arrayOf("e2e4 e7e6", "1...e6: Defesa Francesa; prepara ...d5 com uma estrutura sólida."),
        arrayOf("e2e4 e7e6 d2d4", "2.d4: as brancas ocupam o centro com dois peões."),
        arrayOf("e2e4 e7e6 d2d4 d7d5", "2...d5: as pretas contestam o centro e atacam e4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3", "3.Cc3: protege e4 e mantém a tensão no centro."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6", "3...Cf6: desenvolve o cavalo e ataca e4 (Clássica)."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5", "4.Bg5: crava o cavalo de f6 contra a dama."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7", "4...Be7: desfaz a cravada e protege o rei."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5", "5.e5: o peão ataca o cavalo de f6."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7", "5...Cfd7: o cavalo recua e prepara ...c5."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7", "6.Bxe7: troca de bispos."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7", "6...Dxe7: a dama recaptura."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4", "7.f4: reforça e5 e ganha espaço no flanco do rei."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4 e8g8", "7...O-O: rei em segurança."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4 e8g8 g1f3", "8.Cf3: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4 e8g8 g1f3 c7c5", "8...c5: o golpe típico da Francesa; ataca o peão de d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4 e8g8 g1f3 c7c5 d1d2", "9.Dd2: prepara o roque grande."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4 e8g8 g1f3 c7c5 d1d2 b8c6", "9...Cc6: mais pressão sobre d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4 e8g8 g1f3 c7c5 d1d2 b8c6 e1c1", "10.O-O-O: as brancas rocam para o lado da dama."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7 f2f4 e8g8 g1f3 c7c5 d1d2 b8c6 e1c1 a7a6", "10...a6: prepara ...b5 e o ataque pelo flanco da dama."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 e4e5", "4.e5: o peão ataca o cavalo de f6 e ganha espaço."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 e4e5 f6d7", "4...Cfd7: o cavalo recua e prepara o ataque ...c5."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 e4e5 f6d7 f2f4", "5.f4: reforça o peão de e5."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 e4e5 f6d7 f2f4 c7c5", "5...c5: ataca o centro branco."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4", "3...Bb4: Winawer; crava o cavalo de c3, que protege e4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5", "4.e5: ganha espaço e fecha o centro."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5", "4...c5: ataca d4, a base da corrente de peões branca."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3", "5.a3: pergunta ao bispo; força a troca em c3."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3", "5...Bxc3+: entrega o bispo para estragar a estrutura branca."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3", "6.bxc3: peões dobrados, mas as brancas ficam com o par de bispos."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7", "6...Ce7: desenvolve sem bloquear o bispo de c8."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7 d1g4", "7.Dg4: ataca g7 e o flanco do rei preto."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7 d1g4 d8c7", "7...Dc7: pressiona o peão de e5."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7 g1f3", "7.Cf3: jogo posicional; desenvolve e prepara Bd3."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7 g1f3 d8c7", "7...Dc7: pressiona o peão de e5."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7 g1f3 d8c7 f1d3", "8.Bd3: desenvolve o bispo e prepara o roque."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5 a2a3 b4c3 b2c3 g8e7 g1f3 d8c7 f1d3 b8c6", "8...Cbc6: mais um ataque a d4 e e5."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4d5", "4.exd5: a Troca da Winawer; as brancas simplificam o jogo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4d5 e6d5", "4...exd5: as pretas recapturam; estrutura simétrica."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4d5 e6d5 f1d3", "5.Bd3: desenvolve o bispo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4d5 e6d5 f1d3 b8c6", "5...Cc6: desenvolve e pressiona d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 d5e4", "4...dxe4: Variante Burn; troca o peão central e libera o jogo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 d5e4 c3e4", "5.Cxe4: recaptura e centraliza o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 d5e4 c3e4 f8e7", "5...Be7: desenvolve e prepara a resposta a Bxf6."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 d5e4 c3e4 f8e7 g5f6", "6.Bxf6: troca bispo por cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 d5e4 c3e4 f8e7 g5f6 g7f6", "6...gxf6: recaptura com o peão e mantém o par de bispos."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4", "3...dxe4: Rubinstein; as pretas trocam o peão central e simplificam."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4", "4.Cxe4: recaptura e centraliza o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7", "4...Cd7: prepara ...Cgf6 para trocar cavalos."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3", "5.Cf3: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6", "5...Cgf6: desenvolve e ataca o cavalo de e4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6", "6.Cxf6+: troca de cavalos."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6 d7f6", "6...Cxf6: recaptura e mantém o jogo simples."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6 d7f6 f1d3", "7.Bd3: desenvolve o bispo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6 d7f6 f1d3 c7c5", "7...c5: ataca o centro."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6 d7f6 f1d3 c7c5 d4c5", "8.dxc5: captura o peão de c5 e abre o jogo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6 d7f6 f1d3 c7c5 d4c5 f8c5", "8...Bxc5: recaptura desenvolvendo o bispo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6 d7f6 f1d3 c7c5 d4c5 f8c5 d1e2", "9.De2: prepara o roque."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1c3 d5e4 c3e4 b8d7 g1f3 g8f6 e4f6 d7f6 f1d3 c7c5 d4c5 f8c5 d1e2 e8g8", "9...O-O: rei em segurança."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2", "3.Cd2: Tarrasch; protege e4 sem permitir a cravada ...Bb4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6", "3...Cf6: ataca o peão de e4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5", "4.e5: o peão ataca o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7", "4...Cfd7: o cavalo recua."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3", "5.Bd3: desenvolve o bispo e prepara f4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3 c7c5", "5...c5: ataca d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3 c7c5 c2c3", "6.c3: sustenta o peão de d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3 c7c5 c2c3 b8c6", "6...Cc6: mais pressão sobre d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3 c7c5 c2c3 b8c6 g1e2", "7.Ce2: desenvolve e protege d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3 c7c5 c2c3 b8c6 g1e2 c5d4", "7...cxd4: abre a coluna c."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3 c7c5 c2c3 b8c6 g1e2 c5d4 c3d4", "8.cxd4: recaptura."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7 f1d3 c7c5 c2c3 b8c6 g1e2 c5d4 c3d4 f7f6", "8...f6: ataca e5 e abre o jogo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5", "3...c5: ataca o centro de imediato."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5", "4.exd5: abre o centro."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5 e6d5", "4...exd5: recaptura com formação simétrica."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5 e6d5 g1f3", "5.Cgf3: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5 e6d5 g1f3 b8c6", "5...Cc6: desenvolve e pressiona d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5 e6d5 g1f3 b8c6 f1b5", "6.Bb5: crava o cavalo de c6."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5 e6d5 g1f3 b8c6 f1b5 f8d6", "6...Bd6: desenvolve o bispo, mirando h2."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5 e6d5 g1f3 b8c6 f1b5 f8d6 d4c5", "7.dxc5: ataca o bispo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 b1d2 c7c5 e4d5 e6d5 g1f3 b8c6 f1b5 f8d6 d4c5 d6c5", "7...Bxc5: recaptura."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4d5", "3.exd5: a Troca simplifica a posição."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4d5 e6d5", "3...exd5: peões simétricos; jogo igual."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4d5 e6d5 g1f3", "4.Cf3: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4d5 e6d5 g1f3 g8f6", "4...Cf6: desenvolve e controla e4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4d5 e6d5 g1f3 g8f6 f1d3", "5.Bd3: desenvolve o bispo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4d5 e6d5 g1f3 g8f6 f1d3 f8d6", "5...Bd6: desenvolve o bispo, mirando h2."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4d5 e6d5 g1f3 g8f6 f1d3 f8d6 e1g1", "6.O-O: roque."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4d5 e6d5 g1f3 g8f6 f1d3 f8d6 e1g1 e8g8", "6...O-O: as pretas também rocam."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5", "3.e5: Avanço; as brancas ganham espaço e fecham o centro."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5", "3...c5: ataca a base da corrente de peões, d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3", "4.c3: protege o peão de d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6", "4...Cc6: aumenta a pressão sobre d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3", "5.Cf3: protege d4 e desenvolve."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6", "5...Db6: pressão dupla sobre d4 e b2."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 a2a3", "6.a3: prepara b4 e evita ...Bb4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 a2a3 c5c4", "6...c4: fecha o flanco da dama e ganha espaço."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 a2a3 c5c4 b1d2", "7.Cbd2: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 a2a3 c5c4 b1d2 c8d7", "7...Bd7: desenvolve o bispo que ficou preso."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 f1e2", "6.Be2: desenvolve rápido, mantendo d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 f1e2 c5d4", "6...cxd4: abre o centro."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 f1e2 c5d4 c3d4", "7.cxd4: recaptura."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 f1e2 c5d4 c3d4 g8e7", "7...Ce7: ideia ...Cf5 contra o peão de d4."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 f1e2 c5d4 c3d4 g8e7 b1c3", "8.Cc3: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3 d8b6 f1e2 c5d4 c3d4 g8e7 b1c3 e7f5", "8...Cf5: pressiona d4."),
        arrayOf("e2e4 e7e6 d2d3", "2.d3: ataque indiano do rei; jogo flexível, sem disputar o centro."),
        arrayOf("e2e4 e7e6 d2d3 d7d5", "2...d5: as pretas ocupam o centro."),
        arrayOf("e2e4 e7e6 d2d3 d7d5 b1d2", "3.Cd2: prepara Cgf3 e e5."),
        arrayOf("e2e4 e7e6 d2d3 d7d5 b1d2 g8f6", "3...Cf6: desenvolve e ataca o peão de e4."),
        arrayOf("e2e4 e7e6 d2d3 d7d5 b1d2 g8f6 g1f3", "4.Cgf3: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 d2d3 d7d5 b1d2 g8f6 g1f3 c7c5", "4...c5: contra-ataca o centro."),
        arrayOf("e2e4 e7e6 d2d3 d7d5 b1d2 g8f6 g1f3 c7c5 g2g3", "5.g3: prepara Bg2."),
        arrayOf("e2e4 e7e6 d2d3 d7d5 b1d2 g8f6 g1f3 c7c5 g2g3 b8c6", "5...Cc6: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 d2d3 d7d5 b1d2 g8f6 g1f3 c7c5 g2g3 b8c6 f1g2 f8e7", "6...Be7: prepara o roque."),
        arrayOf("e2e4 e7e6 g1f3", "2.Cf3: evita o gambito de d4 e prepara a Troca."),
        arrayOf("e2e4 e7e6 g1f3 d7d5", "2...d5: mesma ideia central da Francesa."),
        arrayOf("e2e4 e7e6 g1f3 d7d5 e4d5", "3.exd5: simplifica."),
        arrayOf("e2e4 e7e6 g1f3 d7d5 e4d5 e6d5", "3...exd5: peões simétricos."),
        arrayOf("e2e4 e7e6 g1f3 d7d5 e4d5 e6d5 d2d4", "4.d4: o jogo se transpõe para a Troca."),
        arrayOf("e2e4 e7e6 g1f3 d7d5 e4d5 e6d5 d2d4 g8f6", "4...Cf6: desenvolve o cavalo."),
        arrayOf("e2e4 e7e6 g1f3 d7d5 d2d3", "3.d3: jogo calmo, sem a Troca."),
        arrayOf("e2e4 e7e6 g1f3 d7d5 d2d3 g8f6", "3...Cf6: ataca o peão de e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5", "3.Bb5: a Espanhola; o bispo pressiona o cavalo que defende e5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6", "3...a6: defesa Morphy; pergunta ao bispo o que ele vai fazer."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4", "4.Ba4: mantém a pressão e evita a troca imediata."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6", "4...Cf6: desenvolve o cavalo e ataca e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1", "5.O-O: roque; as brancas deixam e4 em jogo."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7", "5...Be7: protege o rei e prepara o roque."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1", "6.Te1: protege e4 e prepara Bxc6 seguido de d4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5", "6...b5: expulsa o bispo de a4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3", "7.Bb3: o bispo ganha a diagonal a2-g8."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6", "7...d6: protege e5 e libera o bispo de c8."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3", "8.c3: prepara d4 e dá casa de retirada ao bispo."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8", "8...O-O: as pretas rocam."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3", "9.h3: tira g4 do bispo preto, evitando ...Bg4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6b8", "9...Cb8: variante Breyer; o cavalo vai para d7 e reforça o centro."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6b8 d2d4", "10.d4: as brancas ocupam o centro."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6b8 d2d4 b8d7", "10...Cbd7: o cavalo chega a d7 e protege e5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6a5", "9...Ca5: variante Chigorin; ataca o bispo e mira c4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6a5 b3c2", "10.Bc2: o bispo recua e continua protegendo e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6a5 b3c2 c7c5", "10...c5: as pretas atacam o centro."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6a5 b3c2 c7c5 d2d4", "11.d4: as brancas reagem no centro."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6a5 b3c2 c7c5 d2d4 d8c7", "11...Dc7: pressiona e5 e protege c5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6", "4.Bxc6: a Troca; estraga a estrutura de peões das pretas."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6", "4...dxc6: as pretas recapturam e ficam com o par de bispos."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1", "5.O-O: roque."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6", "5...f6: protege o peão de e5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6 d2d4", "6.d4: ataca o centro."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6 d2d4 c8g4", "6...Bg4: crava o cavalo de f3."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6 d2d4 c8g4 d4e5", "7.dxe5: abre o centro."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6 d2d4 c8g4 d4e5 d8d1", "7...Dxd1: troca de damas."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6 d2d4 c8g4 d4e5 d8d1 f1d1", "8.Txd1: recaptura."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6 d2d4 c8g4 d4e5 d8d1 f1d1 f6e5", "8...fxe5: as brancas têm maioria no flanco do rei; as pretas, o par de bispos."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6", "3...Cf6: Defesa Berlim; contra-ataca o peão de e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1", "4.O-O: roque."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4", "4...Cxe4: captura o peão de e4."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4", "5.d4: as brancas abrem o centro e atacam o cavalo."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6", "5...Cd6: o cavalo recua e ataca o bispo de b5."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6 b5c6", "6.Bxc6: troca antes que o bispo seja atacado."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6 b5c6 d7c6", "6...dxc6: as pretas recapturam."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6 b5c6 d7c6 d4e5", "7.dxe5: ataca o cavalo de d6."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6 b5c6 d7c6 d4e5 d6f5", "7...Cf5: o cavalo se afasta."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6 b5c6 d7c6 d4e5 d6f5 d1d8", "8.Dxd8+: o famoso final de Berlim; damas trocadas cedo."),
        arrayOf("e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6 b5c6 d7c6 d4e5 d6f5 d1d8 e8d8", "8...Rxd8: o rei perde o roque, mas o final é muito sólido."),
        arrayOf("d2d4", "1.d4: ocupa o centro e libera a dama e o bispo de c1."),
        arrayOf("d2d4 d7d5", "1...d5: as pretas ocupam o centro."),
        arrayOf("d2d4 d7d5 c2c4", "2.c4: Gambito da Dama; oferece um peão para desviar o peão de d5."),
        arrayOf("d2d4 d7d5 c2c4 e7e6", "2...e6: Declinado; protege d5 de forma sólida."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3", "3.Cc3: desenvolve e pressiona d5."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6", "3...Cf6: desenvolve e protege d5."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5", "4.Bg5: crava o cavalo de f6, que protege d5."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7", "4...Be7: desfaz a cravada."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3", "5.e3: estrutura sólida; prepara Cf3 e Bd3."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8", "5...O-O: rei em segurança."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3", "6.Cf3: desenvolve o cavalo."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7", "6...Cbd7: desenvolve e protege o cavalo de f6."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1", "7.Tc1: protege c4 e prepara pressão na coluna c."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1 c7c6", "7...c6: reforça d5 e prepara ...dxc4."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1 c7c6 f1d3", "8.Bd3: desenvolve o bispo."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1 c7c6 f1d3 d5c4", "8...dxc4: as pretas aproveitam que o bispo já gastou tempo."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1 c7c6 f1d3 d5c4 d3c4", "9.Bxc4: recaptura ganhando tempo."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1 c7c6 f1d3 d5c4 d3c4 f6d5", "9...Cd5: troca peças para aliviar o jogo."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1 c7c6 f1d3 d5c4 d3c4 f6d5 g5e7", "10.Bxe7: troca de bispos."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7 a1c1 c7c6 f1d3 d5c4 d3c4 f6d5 g5e7 d8e7", "10...Dxe7: recaptura."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5", "4.cxd5: a Troca; as brancas planejam o ataque de minoria."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5", "4...exd5: estrutura simétrica; o bispo de c8 fica fechado."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5", "5.Bg5: desenvolve o bispo antes de e3."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7", "5...Be7: desenvolve e prepara o roque."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3", "6.e3: sólido."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8", "6...O-O: rei em segurança."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8 f1d3", "7.Bd3: desenvolve o bispo."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8 f1d3 b8d7", "7...Cbd7: desenvolve o cavalo."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8 f1d3 b8d7 g1f3", "8.Cf3: desenvolve o último cavalo."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8 f1d3 b8d7 g1f3 f8e8", "8...Te8: a torre ocupa a coluna e."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8 f1d3 b8d7 g1f3 f8e8 d1c2", "9.Dc2: prepara o ataque de minoria com b4-b5."),
        arrayOf("d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8 f1d3 b8d7 g1f3 f8e8 d1c2 d7f8", "9...Cf8: reorganiza as peças para defender o rei."),
        arrayOf("d2d4 d7d5 c2c4 d5c4", "2...dxc4: as pretas aceitam o gambito."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3", "3.Cf3: desenvolve; o peão será recuperado."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6", "3...Cf6: desenvolve e controla e4."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3", "4.e3: abre o bispo para recuperar o peão de c4."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6", "4...e6: prepara o desenvolvimento do bispo."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4", "5.Bxc4: as brancas recuperam o peão."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5", "5...c5: contra-ataca o centro."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1", "6.O-O: roque."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6", "6...a6: prepara ...b5."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6 d1e2", "7.De2: prepara Td1 e e4."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6 d1e2 b7b5", "7...b5: expulsa o bispo de c4."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6 d1e2 b7b5 c4b3", "8.Bb3: o bispo mantém a diagonal."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6 d1e2 b7b5 c4b3 c8b7", "8...Bb7: desenvolve o bispo."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6 d1e2 b7b5 c4b3 c8b7 f1d1", "9.Td1: pressiona a coluna d."),
        arrayOf("d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6 d1e2 b7b5 c4b3 c8b7 f1d1 b8d7", "9...Cbd7: desenvolve o último cavalo."),
        arrayOf("d2d4 d7d5 c2c4 c7c6", "2...c6: Eslava; protege d5 sem fechar o bispo de c8."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3", "3.Cf3: desenvolve o cavalo."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6", "3...Cf6: desenvolve e protege d5."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3", "4.Cc3: pressiona d5."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4", "4...dxc4: o bispo poderá sair para f5."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4", "5.a4: impede ...b5 e segura o peão de c4."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5", "5...Bf5: desenvolve o bispo antes de jogar e6."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5 e2e3", "6.e3: prepara Bxc4."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5 e2e3 e7e6", "6...e6: abre o bispo de f8."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5 e2e3 e7e6 f1c4", "7.Bxc4: recupera o peão."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5 e2e3 e7e6 f1c4 f8b4", "7...Bb4: crava o cavalo de c3."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5 e2e3 e7e6 f1c4 f8b4 e1g1", "8.O-O: roque."),
        arrayOf("d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5 e2e3 e7e6 f1c4 f8b4 e1g1 b8d7", "8...Cbd7: desenvolve o último cavalo."),
        arrayOf("e2e4 c7c5", "1...c5: Defesa Siciliana; luta pelo centro de forma assimétrica."),
        arrayOf("e2e4 c7c5 g1f3", "2.Cf3: desenvolve o cavalo e prepara d4."),
        arrayOf("e2e4 c7c5 g1f3 d7d6", "2...d6: prepara ...Cf6 e protege o centro."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4", "3.d4: abre o centro."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4", "3...cxd4: as pretas trocam o peão lateral pelo central."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4", "4.Cxd4: o cavalo ocupa o centro."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6", "4...Cf6: ataca o peão de e4."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3", "5.Cc3: protege e4."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6", "5...a6: Najdorf; evita Cb5 e prepara ...b5."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3", "6.Be3: Ataque Inglês; prepara f3, Dd2 e roque grande."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5", "6...e5: expulsa o cavalo de d4 e controla o centro."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3", "7.Cb3: o cavalo recua."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6", "7...Be6: desenvolve e prepara ...d5."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3", "8.f3: protege e4 e prepara o roque grande."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3 f8e7", "8...Be7: desenvolve o bispo."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3 f8e7 d1d2", "9.Dd2: prepara o roque grande."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3 f8e7 d1d2 e8g8", "9...O-O: rei em segurança."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3 f8e7 d1d2 e8g8 e1c1", "10.O-O-O: as brancas rocam para o lado da dama e preparam g4."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3 f8e7 d1d2 e8g8 e1c1 b8d7", "10...Cbd7: desenvolve o último cavalo."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5", "6.Bg5: crava o cavalo de f6 contra a dama."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5 e7e6", "6...e6: sólido; prepara ...Be7 e ...Dc7."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5 e7e6 f2f4", "7.f4: ganha espaço e prepara Df3."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5 e7e6 f2f4 f8e7", "7...Be7: desenvolve o bispo."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5 e7e6 f2f4 f8e7 d1f3", "8.Df3: desenvolve e prepara o roque grande."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5 e7e6 f2f4 f8e7 d1f3 d8c7", "8...Dc7: prepara ...Cbd7 e ...b5."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5 e7e6 f2f4 f8e7 d1f3 d8c7 e1c1", "9.O-O-O: as brancas rocam para o lado da dama."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1g5 e7e6 f2f4 f8e7 d1f3 d8c7 e1c1 b8d7", "9...Cbd7: desenvolve o último cavalo."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6", "5...g6: o Dragão; o bispo vai para g7 e mira a grande diagonal."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3", "6.Be3: Ataque Iugoslavo; prepara f3, Dd2 e roque grande."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7", "6...Bg7: o bispo domina a diagonal longa."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3", "7.f3: protege e4 e prepara o roque grande."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8", "7...O-O: rei em segurança."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2", "8.Dd2: prepara Bh6 para trocar o bispo do Dragão."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2 b8c6", "8...Cc6: pressiona d4."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2 b8c6 f1c4", "9.Bc4: aponta para f7 e prepara o roque grande."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2 b8c6 f1c4 c8d7", "9...Bd7: prepara ...Tc8 e ...Ce5."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2 b8c6 f1c4 c8d7 e1c1", "10.O-O-O: as brancas rocam para o lado da dama."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2 b8c6 f1c4 c8d7 e1c1 a8c8", "10...Tc8: a torre ocupa a coluna c."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2 b8c6 f1c4 c8d7 e1c1 a8c8 c4b3", "11.Bb3: o bispo se afasta da coluna c."),
        arrayOf("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 c1e3 f8g7 f2f3 e8g8 d1d2 b8c6 f1c4 c8d7 e1c1 a8c8 c4b3 c6e5", "11...Ce5: centraliza o cavalo para atacar."),
        arrayOf("e2e4 c7c5 g1f3 b8c6", "2...Cc6: desenvolve e controla d4."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4", "3.d4: abre o centro."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4", "3...cxd4: abre a coluna c."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4", "4.Cxd4: o cavalo ocupa o centro."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6", "4...Cf6: ataca o peão de e4."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3", "5.Cc3: protege e4."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5", "5...e5: Sveshnikov; expulsa o cavalo e aceita o ponto fraco em d5."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5", "6.Cdb5: o cavalo ataca d6."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6", "6...d6: protege o ponto fraco."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6 c1g5", "7.Bg5: crava o cavalo de f6, pressionando d6."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6 c1g5 a7a6", "7...a6: expulsa o cavalo de b5."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6 c1g5 a7a6 b5a3", "8.Ca3: o cavalo vai para c4 pelo flanco."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6 c1g5 a7a6 b5a3 b7b5", "8...b5: ganha espaço e impede Cc4."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6 c1g5 a7a6 b5a3 b7b5 c3d5", "9.Cd5: ocupa o ponto fraco em d5."),
        arrayOf("e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6 c1g5 a7a6 b5a3 b7b5 c3d5 f8e7", "9...Be7: desenvolve o bispo."),
        arrayOf("e2e4 c7c5 c2c3", "2.c3: Alapin; prepara d4 sem permitir ...cxd4 com ganho de tempo."),
        arrayOf("e2e4 c7c5 c2c3 g8f6", "2...Cf6: ataca o peão de e4."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5", "3.e5: ataca o cavalo."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5", "3...Cd5: o cavalo se centraliza."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4", "4.d4: as brancas ocupam o centro."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4 c5d4", "4...cxd4: abre o jogo."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4 c5d4 c3d4", "5.cxd4: recaptura."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4 c5d4 c3d4 d7d6", "5...d6: ataca o peão de e5."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4 c5d4 c3d4 d7d6 g1f3", "6.Cf3: protege e5."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4 c5d4 c3d4 d7d6 g1f3 b8c6", "6...Cc6: desenvolve e pressiona e5 e d4."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4 c5d4 c3d4 d7d6 g1f3 b8c6 f1c4", "7.Bc4: ataca o cavalo de d5."),
        arrayOf("e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4 c5d4 c3d4 d7d6 g1f3 b8c6 f1c4 d5b6", "7...Cb6: o cavalo recua atacando o bispo."),
        arrayOf("e2e4 c7c6", "1...c6: Caro-Kann; prepara ...d5 sem enfraquecer a estrutura."),
        arrayOf("e2e4 c7c6 d2d4", "2.d4: as brancas ocupam o centro."),
        arrayOf("e2e4 c7c6 d2d4 d7d5", "2...d5: as pretas atacam o peão de e4."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3", "3.Cc3: protege e4."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4", "3...dxe4: remove o peão avançado."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4", "4.Cxe4: recaptura."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5", "4...Bf5: desenvolve o bispo antes de jogar e6."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3", "5.Cg3: ataca o bispo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6", "5...Bg6: o bispo recua para uma casa segura."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4", "6.h4: ameaça h5, prendendo o bispo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6", "6...h6: dá a casa h7 ao bispo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3", "7.Cf3: desenvolve o cavalo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3 b8d7", "7...Cd7: desenvolve e prepara ...Cgf6."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3 b8d7 h4h5", "8.h5: ataca o bispo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3 b8d7 h4h5 g6h7", "8...Bh7: o bispo se refugia."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3 b8d7 h4h5 g6h7 f1d3", "9.Bd3: propõe a troca de bispos."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3 b8d7 h4h5 g6h7 f1d3 h7d3", "9...Bxd3: troca de bispos."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3 b8d7 h4h5 g6h7 f1d3 h7d3 d1d3", "10.Dxd3: recaptura."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 g1f3 b8d7 h4h5 g6h7 f1d3 h7d3 d1d3 e7e6", "10...e6: posição sólida; prepara ...Cgf6."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5", "3.e5: Avanço; as brancas ganham espaço."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5", "3...Bf5: o bispo sai antes de ...e6."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3", "4.Cf3: desenvolve o cavalo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6", "4...e6: sólido; fecha a diagonal do bispo de f8."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6 f1e2", "5.Be2: desenvolve o bispo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6 f1e2 c6c5", "5...c5: ataca a base da corrente de peões, d4."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6 f1e2 c6c5 c1e3", "6.Be3: protege d4."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6 f1e2 c6c5 c1e3 c5d4", "6...cxd4: abre a coluna c."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6 f1e2 c6c5 c1e3 c5d4 f3d4", "7.Cxd4: recaptura."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6 f1e2 c6c5 c1e3 c5d4 f3d4 g8e7", "7...Ce7: desenvolve o cavalo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5", "3.exd5: abre o jogo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5", "3...cxd5: formação simétrica; tensão no centro."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4", "4.c4: Ataque Panov; ataca o peão de d5."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6", "4...Cf6: desenvolve e defende d5."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3", "5.Cc3: desenvolve e pressiona d5."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6", "5...e6: protege d5 e abre o bispo de f8."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3", "6.Cf3: desenvolve o cavalo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3 f8e7", "6...Be7: desenvolve e prepara o roque."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3 f8e7 c4d5", "7.cxd5: as brancas trocam o peão de c4."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3 f8e7 c4d5 f6d5", "7...Cxd5: recaptura e centraliza o cavalo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3 f8e7 c4d5 f6d5 f1d3", "8.Bd3: desenvolve o bispo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3 f8e7 c4d5 f6d5 f1d3 b8c6", "8...Cc6: desenvolve e pressiona d4."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3 f8e7 c4d5 f6d5 f1d3 b8c6 e1g1", "9.O-O: roque."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4 g8f6 b1c3 e7e6 g1f3 f8e7 c4d5 f6d5 f1d3 b8c6 e1g1 e8g8", "9...O-O: as pretas também rocam."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3", "4.Bd3: troca simples; o bispo mira h7."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3 b8c6", "4...Cc6: pressiona d4."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3 b8c6 c2c3", "5.c3: protege d4."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3 b8c6 c2c3 g8f6", "5...Cf6: desenvolve o cavalo."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3 b8c6 c2c3 g8f6 c1f4", "6.Bf4: desenvolve antes de jogar e3."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3 b8c6 c2c3 g8f6 c1f4 c8g4", "6...Bg4: desenvolve o bispo ruim antes de ...e6."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3 b8c6 c2c3 g8f6 c1f4 c8g4 d1b3", "7.Db3: ataca b7 e d5."),
        arrayOf("e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3 b8c6 c2c3 g8f6 c1f4 c8g4 d1b3 d8d7", "7...Dd7: protege b7."),
        arrayOf("e2e4 c7c6 b1c3", "2.Cc3: evita d4 e mantém o jogo flexível."),
        arrayOf("e2e4 c7c6 b1c3 d7d5", "2...d5: as pretas atacam o peão de e4."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3", "3.Cf3: protege e4 e deixa d4 em reserva."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4", "3...dxe4: remove o peão avançado."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4", "4.Cxe4: recaptura."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4 c8f5", "4...Bf5: desenvolve o bispo."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4 c8f5 e4g3", "5.Cg3: ataca o bispo."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4 c8f5 e4g3 f5g6", "5...Bg6: o bispo recua para uma casa segura."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4", "6.h4: ameaça h5."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6", "6...h6: dá a casa h7 ao bispo."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 f3e5", "7.Ce5: ataca o bispo."),
        arrayOf("e2e4 c7c6 b1c3 d7d5 g1f3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6 f3e5 g6h7", "7...Bh7: o bispo se refugia.")
    )

    // Treino: frase geral de cada linha (usada quando um lance nao tem frase propria)
    private val LINE_IDEAS = arrayOf(
        arrayOf("Abertura Italiana - Giuoco Pianissimo", "Giuoco Pianissimo: jogo calmo; construa o centro com c3 e d3 e role sem pressa."),
        arrayOf("Abertura Italiana - Giuoco Piano (5.d4)", "Giuoco Piano com 5.d4: as brancas abrem o centro cedo, buscando a iniciativa."),
        arrayOf("Abertura Italiana - Dois Cavalos (4.d3 Bc5)", "Dois Cavalos com 4.d3: posição sólida, com as mesmas ideias do Pianissimo."),
        arrayOf("Abertura Italiana - Dois Cavalos (4.d3 Be7)", "Dois Cavalos com 4...Be7: jogo sólido; desenvolva, role e prepare c3."),
        arrayOf("Abertura Italiana - contra 3...Be7", "Contra 3...Be7: plano calmo com d3, roque e c3."),
        arrayOf("Abertura Francesa - Classica (3.Cc3 Cf6)", "Clássica com 4.Bg5: as pretas desfazem a cravada e atacam o centro com ...c5."),
        arrayOf("Abertura Francesa - Classica (4.e5)", "Clássica com 4.e5: as pretas recuam o cavalo e atacam d4 com ...c5."),
        arrayOf("Abertura Francesa - Winawer", "Winawer: as pretas cravam o cavalo e trocam o bispo para dobrar os peões brancos."),
        arrayOf("Abertura Francesa - Winawer (7.Cf3)", "Winawer com 7.Cf3: jogo posicional; as pretas pressionam d4 e e5."),
        arrayOf("Abertura Francesa - Winawer (troca)", "Winawer com a troca em d5: jogo simétrico e tranquilo."),
        arrayOf("Abertura Francesa - Classica (Burn)", "Variante Burn: as pretas trocam o peão central e aceitam peões dobrados em troca de solidez."),
        arrayOf("Abertura Francesa - Rubinstein", "Rubinstein: as pretas trocam em e4 e simplificam, com posição sólida."),
        arrayOf("Abertura Francesa - Tarrasch (3...Cf6)", "Tarrasch com 3...Cf6: as pretas recuam o cavalo e atacam d4 com ...c5."),
        arrayOf("Abertura Francesa - Tarrasch (3...c5)", "Tarrasch com 3...c5: as pretas atacam o centro de imediato."),
        arrayOf("Abertura Francesa - Troca", "Troca: posição simétrica; desenvolva as peças e roque para igualar."),
        arrayOf("Abertura Francesa - Avanco", "Avanço: as pretas atacam a base da corrente de peões com ...c5 e ...Db6."),
        arrayOf("Abertura Francesa - Avanco (outra 6a jogada)", "Avanço com 6.Be2: as pretas trocam em d4 e pressionam com ...Cf5."),
        arrayOf("Abertura Francesa - contra 2.d3 (ataque indiano)", "Contra 2.d3: ocupe o centro com ...d5 e desenvolva com calma."),
        arrayOf("Abertura Francesa - contra 2.Cf3 (troca)", "Contra 2.Cf3: as pretas jogam ...d5 e chegam a uma posição simétrica."),
        arrayOf("Abertura Francesa - contra 2.Cf3 3.d3", "Contra 3.d3: jogo calmo; desenvolva e role."),
        arrayOf("Abertura Espanhola (Ruy López) - Fechada (Breyer)", "Espanhola Fechada, Breyer: as pretas reagrupam o cavalo em d7 para sustentar o centro."),
        arrayOf("Abertura Espanhola (Ruy López) - Fechada (Chigorin)", "Espanhola Fechada, Chigorin: as pretas levam o cavalo a a5 e c4 e atacam com ...c5."),
        arrayOf("Abertura Espanhola (Ruy López) - Troca", "Espanhola, Troca: as brancas estragam os peões das pretas; as pretas ficam com os bispos."),
        arrayOf("Abertura Espanhola (Ruy López) - Berlim", "Defesa Berlim: damas trocadas cedo, num final sólido e difícil de vencer."),
        arrayOf("Gambito da Dama - Declinado (Ortodoxa)", "Declinado ortodoxo: as pretas mantêm o centro sólido e aliviam o jogo trocando peças."),
        arrayOf("Gambito da Dama - Declinado (Troca)", "Declinado, Troca: as brancas planejam o ataque de minoria; as pretas defendem o rei."),
        arrayOf("Gambito da Dama - Aceito", "Gambito aceito: as pretas pegam o peão e devolvem para completar o desenvolvimento."),
        arrayOf("Gambito da Dama - Eslava", "Eslava: as pretas protegem d5 com ...c6 e desenvolvem o bispo de c8 para fora."),
        arrayOf("Abertura Siciliana - Najdorf (6.Be3)", "Najdorf contra o Ataque Inglês: as brancas atacam no flanco do rei; as pretas jogam no da dama."),
        arrayOf("Abertura Siciliana - Najdorf (6.Bg5)", "Najdorf contra 6.Bg5: as pretas desfazem a cravada e contra-atacam no flanco da dama."),
        arrayOf("Abertura Siciliana - Dragão", "Dragão: o bispo em g7 mira a grande diagonal; as brancas atacam o rei com o roque grande."),
        arrayOf("Abertura Siciliana - Sveshnikov", "Sveshnikov: as pretas aceitam o ponto fraco em d5 em troca de atividade das peças."),
        arrayOf("Abertura Siciliana - contra Alapin (2.c3)", "Contra a Alapin: as pretas atacam o centro com ...Cf6 e ...d6 e pressionam o peão de e5."),
        arrayOf("Abertura Caro-Kann - Clássica", "Caro-Kann clássica: o bispo sai para f5 e depois as pretas jogam ...e6 numa posição sólida."),
        arrayOf("Abertura Caro-Kann - Avanço", "Caro-Kann, Avanço: o bispo fica fora da corrente de peões e as pretas atacam com ...c5."),
        arrayOf("Abertura Caro-Kann - Panov", "Panov: as brancas ganham espaço no centro; as pretas defendem com ...e6 e ...Cc6."),
        arrayOf("Abertura Caro-Kann - Troca", "Caro-Kann, Troca: posição simétrica; as pretas tiram o bispo de c8 antes de jogar ...e6."),
        arrayOf("Abertura Caro-Kann - contra 2.Cc3", "Contra 2.Cc3: as pretas jogam ...d5 e chegam a uma posição parecida com a clássica.")
    )

    private var ideaMap: HashMap<String, String>? = null

    @Synchronized
    private fun ideas(): HashMap<String, String> {
        val cur = ideaMap
        if (cur != null) return cur
        val m = HashMap<String, String>()
        for (a in IDEAS) m[a[0]] = a[1]
        for (a in LINE_IDEAS) m["#" + a[0]] = a[1]
        ideaMap = m
        return m
    }

    // Frase do lance que fecha a sequencia "prefix" (UCI separado por espaco), ou null se nao ha
    fun ideaFor(prefix: String): String? = ideas()[prefix]

    // Frase geral da linha
    fun lineIdea(name: String): String = ideas()["#" + name] ?: "Siga a teoria: desenvolva as peças e proteja o rei."

    private var map: HashMap<String, Entry>? = null

    private fun startPos(): ChessPos {
        val b = IntArray(64)
        val back = intArrayOf(Chess.R, Chess.N, Chess.B, Chess.Q, Chess.K, Chess.B, Chess.N, Chess.R)
        for (f in 0 until 8) {
            b[f] = back[f]
            b[8 + f] = Chess.P
            b[48 + f] = -Chess.P
            b[56 + f] = -back[f]
        }
        return ChessPos(b, 1, 15, -1)
    }

    @Synchronized
    private fun build(): HashMap<String, Entry> {
        val cur = map
        if (cur != null) return cur
        val m = HashMap<String, Entry>()
        val buf = IntArray(256)
        for (line in LINES) {
            val lineSide = if (line[1] == "B") 1 else -1
            val fam = if (line[0].startsWith("Abertura Francesa")) "F" else "I"
            var cp = startPos()
            for (tok in line[2].split(" ")) {
                if (tok.isEmpty()) continue
                val n = Chess.legal(cp, buf)
                var found = -1
                for (k in 0 until n) {
                    if (Analyzer.uciOf(buf[k]) == tok) found = buf[k]
                }
                if (found < 0) break
                if (cp.side == lineSide) {
                    val key = Analyzer.keyOf(cp)
                    if (key.isNotEmpty()) {
                        var e = m[fam + key]
                        if (e == null) {
                            e = Entry(line[0])
                            m[fam + key] = e
                        }
                        if (!e.moves.contains(tok)) e.moves.add(tok)
                    }
                }
                cp = Chess.make(cp, found)
            }
        }
        map = m
        return m
    }

    /**
     * Resposta do livro para a posicao pos, ou null se ela nao esta no livro.
     * me = 1 brancas, -1 pretas (o lado do usuario). Se a vez ainda e so um chute, assume que e a vez do usuario
     * (so acerta se a posicao for mesmo uma do livro com o usuario a jogar).
     */
    fun lookup(pos: Position, me: Int, mode: Int = 0): HintPart? {
        if (me != 1 && me != -1) return null
        if (mode == 3) return null
        val myTurn = if (me == 1) 1 else 2
        if (pos.turnKnown && pos.turn != myTurn) return null
        val b = IntArray(64)
        var wk = 0
        var bk = 0
        for (i in 0 until 64) {
            val c = pos.colors[i].toInt()
            if (c == 0) continue
            val t = pos.types[i].toInt()
            if (t !in 1..6) return null
            val file = if (pos.inverted) 7 - i % 8 else i % 8
            val rank = if (pos.inverted) i / 8 else 7 - i / 8
            b[rank * 8 + file] = if (c == 1) t else -t
            if (t == Chess.K) {
                if (c == 1) wk++ else bk++
            }
        }
        if (wk != 1 || bk != 1) return null
        var castle = 0
        for (ch in pos.castle) {
            if (ch == 'K') castle = castle or 1
            if (ch == 'Q') castle = castle or 2
            if (ch == 'k') castle = castle or 4
            if (ch == 'q') castle = castle or 8
        }
        val cp = ChessPos(b, me, castle, -1)
        val key = Analyzer.keyOf(cp)
        if (key.isEmpty()) return null
        var e: Entry? = null
        if (mode == 0 || mode == 1) e = build()["F" + key]
        if (e == null && (mode == 0 || mode == 2)) e = build()["I" + key]
        if (e == null) return null
        val buf = IntArray(256)
        val n = Chess.legal(cp, buf)
        val found = ArrayList<Int>()
        for (u in e.moves) {
            for (k in 0 until n) {
                if (Analyzer.uciOf(buf[k]) == u) {
                    found.add(buf[k])
                    break
                }
            }
        }
        if (found.isEmpty()) return null
        val who = if (me == 1) "brancas" else "pretas"
        val sb = StringBuilder()
        sb.append("Livro: ").append(e.name).append(" (resposta na hora, sem motor)")
        sb.append("\nMelhor (").append(who).append("): ").append(Analyzer.moveLabel(cp, found[0])).append(" | livro")
        if (found.size > 1) sb.append("\n2o melhor: ").append(Analyzer.moveLabel(cp, found[1])).append(" | livro")
        if (found.size > 2) {
            sb.append("\nOutras do livro:")
            for (k in 2 until found.size) sb.append(' ').append(Analyzer.moveLabel(cp, found[k])).append(';')
        }
        sb.append("\nMotor: livro de aberturas")
        val arrows = ArrayList<IntArray>()
        for (k in 0 until minOf(2, found.size)) {
            arrows.add(
                intArrayOf(
                    Analyzer.screenOf(Chess.mFrom(found[k]), pos.inverted),
                    Analyzer.screenOf(Chess.mTo(found[k]), pos.inverted)
                )
            )
        }
        return HintPart(sb.toString(), arrows, me)
    }
}
