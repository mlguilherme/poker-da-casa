package pt.marcio.pokerdacasa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Avaliação de mãos de poker (5 a 7 cartas) e equity por Monte Carlo.
 * Sem dependências Android: testável na JVM.
 *
 * Pontuação comparável: categoria nos bits altos, depois até 5 valores de
 * desempate (kickers) em nibbles. Maior = mão mais forte; igual = empate.
 */
public final class HandEval {
    private HandEval() { }

    public static final int CARTA_ALTA = 0, PAR = 1, DOIS_PARES = 2, TRIO = 3,
            SEQUENCIA = 4, COR = 5, FULL_HOUSE = 6, QUADRA = 7,
            SEQUENCIA_COR = 8, ROYAL = 9;

    private static final String[] NOMES = {
            "Carta alta", "Par", "Dois pares", "Trio", "Sequência",
            "Cor", "Full house", "Quadra", "Sequência de cor", "Royal flush"
    };

    public static String categoryName(int category) { return NOMES[category]; }
    public static int categoryOf(long score) { return (int) (score >> 20); }

    /** Resultado: pontuação, categoria e as 5 cartas que formam a mão. */
    public static final class Result {
        public final long score;
        public final int category;
        public final Card[] best5;
        Result(long score, Card[] best5) {
            this.score = score;
            this.category = categoryOf(score);
            this.best5 = best5;
        }
        public String name() { return NOMES[category]; }
    }

    /** Avalia 5, 6 ou 7 cartas e devolve a melhor mão de 5. */
    public static Result evaluate(Card[] cards) {
        int n = cards.length;
        if (n < 5 || n > 7) throw new IllegalArgumentException("5 a 7 cartas: " + n);
        if (n == 5) return new Result(eval5(cards), cards.clone());
        long best = -1;
        Card[] best5 = null;
        // todas as combinações de 5
        int[] idx = {0, 1, 2, 3, 4};
        Card[] five = new Card[5];
        while (true) {
            for (int i = 0; i < 5; i++) five[i] = cards[idx[i]];
            long s = eval5(five);
            if (s > best) { best = s; best5 = five.clone(); }
            int i = 4;
            while (i >= 0 && idx[i] == n - 5 + i) i--;
            if (i < 0) break;
            idx[i]++;
            for (int j = i + 1; j < 5; j++) idx[j] = idx[j - 1] + 1;
        }
        return new Result(best, best5);
    }

    /** Pontuação de exatamente 5 cartas. */
    public static long eval5(Card[] c) {
        int[] ranks = new int[5];
        boolean flush = true;
        for (int i = 0; i < 5; i++) {
            ranks[i] = c[i].rank;
            if (c[i].suit != c[0].suit) flush = false;
        }
        Arrays.sort(ranks); // crescente
        // contagens por valor
        int[] count = new int[15];
        for (int r : ranks) count[r]++;
        // grupos ordenados por (contagem desc, valor desc)
        int[][] groups = new int[5][2]; // [contagem, valor]
        int g = 0;
        for (int r = 14; r >= 2; r--) if (count[r] > 0) { groups[g][0] = count[r]; groups[g][1] = r; g++; }
        // ordena grupos por contagem desc mantendo valor desc em empate
        for (int i = 0; i < g; i++) for (int j = i + 1; j < g; j++) {
            if (groups[j][0] > groups[i][0]) {
                int[] t = groups[i]; groups[i] = groups[j]; groups[j] = t;
            }
        }
        boolean straight = false;
        int straightHigh = 0;
        if (g == 5) {
            if (ranks[4] - ranks[0] == 4) { straight = true; straightHigh = ranks[4]; }
            else if (ranks[0] == 2 && ranks[1] == 3 && ranks[2] == 4 && ranks[3] == 5 && ranks[4] == 14) {
                straight = true; straightHigh = 5; // roda A-2-3-4-5
            }
        }
        int category;
        int[] tie = new int[5];
        if (straight && flush) {
            category = straightHigh == 14 ? ROYAL : SEQUENCIA_COR;
            tie[0] = straightHigh;
        } else if (groups[0][0] == 4) {
            category = QUADRA;
            tie[0] = groups[0][1]; tie[1] = groups[1][1];
        } else if (groups[0][0] == 3 && groups[1][0] == 2) {
            category = FULL_HOUSE;
            tie[0] = groups[0][1]; tie[1] = groups[1][1];
        } else if (flush) {
            category = COR;
            for (int i = 0; i < 5; i++) tie[i] = ranks[4 - i];
        } else if (straight) {
            category = SEQUENCIA;
            tie[0] = straightHigh;
        } else if (groups[0][0] == 3) {
            category = TRIO;
            tie[0] = groups[0][1];
            int k = 1;
            for (int i = 1; i < g; i++) tie[k++] = groups[i][1];
        } else if (groups[0][0] == 2 && groups[1][0] == 2) {
            category = DOIS_PARES;
            tie[0] = Math.max(groups[0][1], groups[1][1]);
            tie[1] = Math.min(groups[0][1], groups[1][1]);
            tie[2] = groups[2][1];
        } else if (groups[0][0] == 2) {
            category = PAR;
            tie[0] = groups[0][1];
            int k = 1;
            for (int i = 1; i < g; i++) tie[k++] = groups[i][1];
        } else {
            category = CARTA_ALTA;
            for (int i = 0; i < 5; i++) tie[i] = ranks[4 - i];
        }
        long score = ((long) category) << 20;
        for (int i = 0; i < 5; i++) score |= ((long) tie[i]) << (16 - 4 * i);
        return score;
    }

    /**
     * Equity estimada (0..1) da mão hero contra {@code opponents} mãos aleatórias,
     * dado o board atual (0, 3, 4 ou 5 cartas). Empates contam fração do pote.
     */
    public static double equity(Card[] hero, Card[] board, int opponents, int iterations, Random rng) {
        if (opponents <= 0) return 1.0;
        boolean[] used = new boolean[52];
        for (Card c : hero) used[c.id()] = true;
        for (Card c : board) used[c.id()] = true;
        int[] deck = new int[52];
        int dn = 0;
        for (int i = 0; i < 52; i++) if (!used[i]) deck[dn++] = i;
        int needBoard = 5 - board.length;
        int draw = needBoard + 2 * opponents;
        Card[] heroAll = new Card[7];
        heroAll[0] = hero[0]; heroAll[1] = hero[1];
        Card[] oppAll = new Card[7];
        double total = 0;
        int[] work = new int[dn];
        for (int it = 0; it < iterations; it++) {
            System.arraycopy(deck, 0, work, 0, dn);
            // Fisher-Yates parcial: só as cartas necessárias
            for (int i = 0; i < draw; i++) {
                int j = i + rng.nextInt(dn - i);
                int t = work[i]; work[i] = work[j]; work[j] = t;
            }
            for (int i = 0; i < board.length; i++) {
                heroAll[2 + i] = board[i];
                oppAll[2 + i] = board[i];
            }
            for (int i = 0; i < needBoard; i++) {
                Card c = Card.fromId(work[i]);
                heroAll[2 + board.length + i] = c;
                oppAll[2 + board.length + i] = c;
            }
            long heroScore = evaluate(heroAll).score;
            int better = 0, tied = 0;
            for (int o = 0; o < opponents; o++) {
                oppAll[0] = Card.fromId(work[needBoard + 2 * o]);
                oppAll[1] = Card.fromId(work[needBoard + 2 * o + 1]);
                long s = evaluate(oppAll).score;
                if (s > heroScore) better++;
                else if (s == heroScore) tied++;
            }
            if (better == 0) total += 1.0 / (tied + 1);
        }
        return total / iterations;
    }

    /** Descrição curta da mão inicial (pré-flop) em pt-PT. */
    public static String holeDescription(Card[] hole) {
        Card a = hole[0], b = hole[1];
        if (a.rank == b.rank) return "Par de " + a.rankName().toLowerCase() + "s na mão";
        String s = a.rankName() + " e " + b.rankName();
        if (a.suit == b.suit) s += " do mesmo naipe";
        int gap = Math.abs(a.rank - b.rank);
        if (gap == 1) s += ", ligadas";
        return s;
    }

    /** Força pré-flop aproximada 0..1 (fórmula de Chen normalizada). */
    public static double chenStrength(Card[] hole) {
        int hi = Math.max(hole[0].rank, hole[1].rank);
        int lo = Math.min(hole[0].rank, hole[1].rank);
        double score;
        if (hi == 14) score = 10;
        else if (hi == 13) score = 8;
        else if (hi == 12) score = 7;
        else if (hi == 11) score = 6;
        else score = hi / 2.0;
        if (hi == lo) score = Math.max(5, score * 2);
        else {
            if (hole[0].suit == hole[1].suit) score += 2;
            int gap = hi - lo - 1;
            if (gap == 1) score -= 1;
            else if (gap == 2) score -= 2;
            else if (gap == 3) score -= 4;
            else if (gap >= 4) score -= 5;
            if (gap <= 1 && hi < 12) score += 1;
        }
        return Math.max(0, Math.min(1, score / 20.0));
    }

    /** Baralho completo baralhado. */
    public static List<Card> shuffledDeck(Random rng) {
        List<Card> deck = new ArrayList<>(52);
        for (int s = 0; s < 4; s++) for (int r = 2; r <= 14; r++) deck.add(new Card(r, s));
        for (int i = deck.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            Card t = deck.get(i); deck.set(i, deck.get(j)); deck.set(j, t);
        }
        return deck;
    }
}
