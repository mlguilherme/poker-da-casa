package pt.marcio.pokerdacasa;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Testes JVM do motor de poker. Falha o build se algo regredir. */
public final class TestMain {
    private static int checks = 0;

    private static void check(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError("FALHOU: " + msg);
    }

    private static Card c(String s) {
        int suit;
        switch (s.charAt(s.length() - 1)) {
            case 's': suit = Card.ESPADAS; break;
            case 'h': suit = Card.COPAS; break;
            case 'd': suit = Card.OUROS; break;
            default: suit = Card.PAUS;
        }
        String r = s.substring(0, s.length() - 1);
        int rank;
        switch (r) {
            case "A": rank = 14; break;
            case "K": rank = 13; break;
            case "Q": rank = 12; break;
            case "J": rank = 11; break;
            case "T": rank = 10; break;
            default: rank = Integer.parseInt(r);
        }
        return new Card(rank, suit);
    }

    private static Card[] hand(String... ss) {
        Card[] out = new Card[ss.length];
        for (int i = 0; i < ss.length; i++) out[i] = c(ss[i]);
        return out;
    }

    private static long score(String... ss) { return HandEval.evaluate(hand(ss)).score; }

    private static PokerEngine engine(int players, int stack) {
        String[] names = new String[players];
        boolean[] bots = new boolean[players];
        for (int i = 0; i < players; i++) { names[i] = "P" + i; bots[i] = i > 0; }
        return new PokerEngine(names, bots, stack, 5, 10, new Random(42));
    }

    private static void stackDeck(PokerEngine e, String... cards) {
        List<Card> deck = new ArrayList<>();
        for (String s : cards) deck.add(c(s));
        // completa com cartas restantes quaisquer
        boolean[] used = new boolean[52];
        for (Card card : deck) used[card.id()] = true;
        for (int id = 0; id < 52; id++) if (!used[id]) deck.add(Card.fromId(id));
        e.stackDeck(deck);
    }

    public static void main(String[] args) {
        testCategories();
        testKickersAndTies();
        testEquity();
        testBlindsAndOrder();
        testHeadsUp();
        testMinRaiseAndReopen();
        testSidePot();
        testSplitPotOddChip();
        testUncalledRefund();
        testBotSimulations();
        testSuggestion();
        testTableLayout();
        testCardArt();
        System.out.println("Poker da Casa: " + checks + " verificações OK");
    }

    private static void testCategories() {
        check(HandEval.evaluate(hand("As", "Ks", "Qs", "Js", "Ts", "2d", "3c")).category == HandEval.ROYAL, "royal");
        check(HandEval.evaluate(hand("9s", "8s", "7s", "6s", "5s", "2d", "3c")).category == HandEval.SEQUENCIA_COR, "seq cor");
        check(HandEval.evaluate(hand("9s", "9h", "9d", "9c", "5s", "2d", "3c")).category == HandEval.QUADRA, "quadra");
        check(HandEval.evaluate(hand("9s", "9h", "9d", "5c", "5s", "2d", "3c")).category == HandEval.FULL_HOUSE, "full");
        check(HandEval.evaluate(hand("As", "9s", "7s", "5s", "2s", "Kd", "3c")).category == HandEval.COR, "cor");
        check(HandEval.evaluate(hand("9s", "8h", "7d", "6c", "5s", "Kd", "3c")).category == HandEval.SEQUENCIA, "sequência");
        check(HandEval.evaluate(hand("9s", "9h", "9d", "6c", "5s", "Kd", "3c")).category == HandEval.TRIO, "trio");
        check(HandEval.evaluate(hand("9s", "9h", "6d", "6c", "5s", "Kd", "3c")).category == HandEval.DOIS_PARES, "dois pares");
        check(HandEval.evaluate(hand("9s", "9h", "6d", "8c", "5s", "Kd", "3c")).category == HandEval.PAR, "par");
        check(HandEval.evaluate(hand("As", "9h", "6d", "8c", "5s", "Kd", "3c")).category == HandEval.CARTA_ALTA, "carta alta");
        // roda A-2-3-4-5 é sequência com topo 5
        check(score("As", "2h", "3d", "4c", "5s", "Kd", "Qc") > score("Ks", "Kh", "Kd", "6c", "5s", "2d", "3c"), "roda bate trio");
        check(score("As", "2h", "3d", "4c", "5s", "Kd", "Qc") < score("6s", "2h", "3d", "4c", "5s", "Kd", "Qc"), "roda perde para sequência ao 6");
        // ordem total das categorias
        check(score("As", "Ks", "Qs", "Js", "Ts") > score("9s", "8s", "7s", "6s", "5s"), "royal > seq cor");
        check(score("9s", "9h", "9d", "9c", "5s") > score("As", "Ah", "Ad", "Kc", "Ks"), "quadra > full");
        check(score("2s", "2h", "2d", "3c", "3s") > score("As", "Ks", "9s", "5s", "2s"), "full > cor");
        check(score("2s", "5s", "9s", "Ks", "As") > score("As", "Kh", "Qd", "Jc", "Ts"), "cor > sequência");
    }

    private static void testKickersAndTies() {
        check(score("As", "Ah", "Kd", "7c", "5s", "2d", "3c") > score("As", "Ah", "Qd", "7c", "5s", "2d", "3c"), "kicker K > Q");
        check(score("As", "Ah", "Kd", "Kc", "5s", "2d", "3c") > score("As", "Ah", "Qd", "Qc", "Ks", "2d", "3c"), "dois pares: segundo par decide");
        check(score("Ks", "Kh", "Kd", "2c", "2s", "3d", "4c") > score("Qs", "Qh", "Qd", "Ac", "As", "3d", "4c"), "full: trio decide");
        check(score("As", "9s", "7s", "5s", "3s", "Kd", "Qc") > score("Ks", "Qs", "7s", "5s", "3s", "Ad", "Qc"), "cor: carta alta decide");
        check(score("9s", "9h", "9d", "9c", "As", "2d", "3c") > score("9s", "9h", "9d", "9c", "Ks", "2d", "3c"), "quadra: kicker");
        // empate: board joga para os dois
        long a = score("2c", "3d", "As", "Kd", "Qc", "Jh", "Ts");
        long b = score("4c", "5d", "As", "Kd", "Qc", "Jh", "Ts");
        check(a == b, "empate com board a jogar");
        // melhor de 7: dois trios vira full house do trio maior
        check(HandEval.evaluate(hand("Ks", "Kh", "Kd", "9c", "9s", "9d", "2c")).category == HandEval.FULL_HOUSE, "dois trios = full");
        check(score("Ks", "Kh", "Kd", "9c", "9s", "9d", "2c") > score("9s", "9h", "9d", "Kc", "Ks", "2d", "3c"), "full de reis > full de noves");
    }

    private static void testEquity() {
        Random rng = new Random(7);
        double aa = HandEval.equity(hand("As", "Ah"), new Card[0], 1, 4000, rng);
        check(aa > 0.78 && aa < 0.92, "AA equity ~0.85: " + aa);
        double trash = HandEval.equity(hand("7s", "2d"), new Card[0], 1, 4000, rng);
        check(trash > 0.25 && trash < 0.45, "72o equity baixa: " + trash);
        double nuts = HandEval.equity(hand("As", "Ks"), hand("Qs", "Js", "Ts", "2d", "3c"), 3, 200, rng);
        check(nuts == 1.0, "royal no river = 100%");
        double aaMulti = HandEval.equity(hand("As", "Ah"), new Card[0], 5, 4000, rng);
        check(aaMulti < aa, "AA perde equity com mais adversários");
        check(HandEval.chenStrength(hand("As", "Ah")) > HandEval.chenStrength(hand("7s", "2d")), "Chen AA > 72o");
    }

    private static void testBlindsAndOrder() {
        PokerEngine e = engine(4, 1000);
        e.startHand();
        check(e.dealer == 0, "dealer inicial P0");
        check(e.players.get(1).bet == 5, "SB=5");
        check(e.players.get(2).bet == 10, "BB=10");
        check(e.actor == 3, "UTG age primeiro");
        check(e.currentBet == 10 && e.minRaise == 10, "aposta atual e raise mínimo");
        check(e.potTotal() == 15, "pote dos blinds");
        // todos igualam/desistem até ao BB, que pode passar
        e.act(PokerEngine.Action.CALL, 0); // P3
        check(e.actor == 0, "dealer a seguir");
        e.act(PokerEngine.Action.FOLD, 0); // P0
        check(e.actor == 1, "SB a seguir");
        e.act(PokerEngine.Action.CALL, 0); // P1 completa
        check(e.actor == 2, "BB tem opção");
        e.act(PokerEngine.Action.CHECK, 0); // P2
        check(e.street == 1 && e.board.size() == 3, "flop");
        check(e.actor == 1, "pós-flop começa o SB (primeiro ativo à esquerda do dealer)");
        check(e.potTotal() == 30, "pote no flop");
        // dealer roda na mão seguinte
        while (!e.handOver) {
            if (e.toCall(e.actor) == 0) e.act(PokerEngine.Action.CHECK, 0);
            else e.act(PokerEngine.Action.CALL, 0);
        }
        e.startHand();
        check(e.dealer == 1, "dealer roda");
    }

    private static void testHeadsUp() {
        PokerEngine e = engine(2, 1000);
        e.startHand();
        check(e.dealer == 0, "HU dealer P0");
        check(e.players.get(0).bet == 5, "HU dealer é SB");
        check(e.players.get(1).bet == 10, "HU outro é BB");
        check(e.actor == 0, "HU dealer age primeiro pré-flop");
        e.act(PokerEngine.Action.CALL, 0);
        check(e.actor == 1, "BB opção");
        e.act(PokerEngine.Action.CHECK, 0);
        check(e.street == 1, "flop HU");
        check(e.actor == 1, "HU pós-flop BB age primeiro");
    }

    private static void testMinRaiseAndReopen() {
        PokerEngine e = engine(3, 1000);
        e.startHand(); // dealer P0=UTG, SB P1, BB P2
        boolean threw = false;
        try { e.act(PokerEngine.Action.RAISE_TO, 15); } catch (IllegalArgumentException ex) { threw = true; }
        check(threw, "raise abaixo do mínimo rejeitado");
        e.act(PokerEngine.Action.RAISE_TO, 30); // P0 sobe para 30 (raise de 20)
        check(e.minRaise == 20, "novo raise mínimo = 20");
        check(e.actor == 1, "SB responde");
        threw = false;
        try { e.act(PokerEngine.Action.RAISE_TO, 40); } catch (IllegalArgumentException ex) { threw = true; }
        check(threw, "re-raise mínimo é 50");
        e.act(PokerEngine.Action.CALL, 0); // P1
        e.act(PokerEngine.Action.FOLD, 0); // P2
        check(e.street == 1, "flop depois de igualar");

        // all-in incompleto não reabre apostas para quem já agiu
        PokerEngine e2 = engine(3, 1000);
        e2.players.get(2).stack = 45; // BB curto
        e2.startHand();
        e2.act(PokerEngine.Action.RAISE_TO, 30); // P0
        e2.act(PokerEngine.Action.CALL, 0);      // P1 iguala 30
        e2.act(PokerEngine.Action.ALL_IN, 0);    // P2 all-in 45 (subida de 15 < 20)
        check(e2.currentBet == 45, "aposta atual sobe para 45");
        check(e2.actor == 0, "P0 tem de responder");
        check(!e2.canRaise(0), "P0 não pode re-subir (aposta não reabriu)");
        e2.act(PokerEngine.Action.CALL, 0);
        check(!e2.canRaise(1), "P1 também não pode re-subir");
        e2.act(PokerEngine.Action.CALL, 0);
        check(e2.street == 1, "flop com side pot por vir");
    }

    private static void testSidePot() {
        PokerEngine e = engine(3, 300);
        e.players.get(0).stack = 100;
        // distribuição a partir de P1: P1,P2,P0 / P1,P2,P0, depois board
        stackDeck(e, "Ks", "Qs", "As", "Kh", "Qh", "Ah", "2c", "7d", "9h", "Js", "4c");
        e.startHand();
        check(e.actor == 0, "UTG P0");
        e.act(PokerEngine.Action.ALL_IN, 0);      // P0 all-in 100 com AA
        e.act(PokerEngine.Action.ALL_IN, 0);      // P1 all-in 300 com KK
        e.act(PokerEngine.Action.CALL, 0);        // P2 iguala 300 com QQ
        check(e.handOver, "mão termina em showdown automático");
        check(e.board.size() == 5, "board completo");
        check(e.players.get(0).stack == 300, "AA ganha pote principal 300: " + e.players.get(0).stack);
        check(e.players.get(1).stack == 400, "KK ganha side pot 400: " + e.players.get(1).stack);
        check(e.players.get(2).stack == 0, "QQ perde tudo");
        check(e.results.size() == 2, "dois potes");
    }

    private static void testSplitPotOddChip() {
        PokerEngine e = engine(3, 1000);
        // board broadway: todos jogam o board
        stackDeck(e, "2c", "4c", "6c", "3d", "5d", "7d", "As", "Kd", "Qc", "Jh", "Ts");
        e.startHand(); // dealer P0, SB P1, BB P2, UTG P0
        e.act(PokerEngine.Action.CALL, 0);  // P0 iguala 10
        e.act(PokerEngine.Action.FOLD, 0);  // P1 desiste (5 no pote)
        e.act(PokerEngine.Action.CHECK, 0); // P2
        while (!e.handOver) e.act(PokerEngine.Action.CHECK, 0);
        check(e.potTotal() == 0 || e.totalPotAwarded == 25, "pote de 25");
        check(e.results.size() == 1 && e.results.get(0).winners.size() == 2, "pote dividido por 2");
        // 25/2 = 12 + ficha ímpar para P2 (primeiro vencedor à esquerda do dealer)
        check(e.players.get(0).stack == 1000 - 10 + 12, "P0 recebe 12: " + e.players.get(0).stack);
        check(e.players.get(2).stack == 1000 - 10 + 13, "P2 recebe 13: " + e.players.get(2).stack);
        check(e.players.get(1).stack == 995, "P1 perdeu o blind");
    }

    private static void testUncalledRefund() {
        PokerEngine e = engine(2, 1000);
        e.startHand();
        e.act(PokerEngine.Action.RAISE_TO, 100); // dealer/SB sobe para 100
        e.act(PokerEngine.Action.FOLD, 0);       // BB desiste
        check(e.handOver, "mão acaba");
        check(e.players.get(0).stack == 1010, "aposta não igualada devolvida, ganha blinds: " + e.players.get(0).stack);
        check(e.players.get(1).stack == 990, "BB perde 10");
    }

    private static void testBotSimulations() {
        Random rng = new Random(123);
        int hands = 0;
        for (int difficulty = 0; difficulty <= 2; difficulty++) {
            PokerEngine e = engine(6, 1000);
            double[][] profiles = {{0.3, 0.7}, {0.6, 0.4}, {0.85, 0.8}, {0.45, 0.3}, {0.7, 0.6}, {0.5, 0.5}};
            for (int i = 0; i < 6; i++) {
                e.players.get(i).looseness = profiles[i][0];
                e.players.get(i).aggression = profiles[i][1];
            }
            for (int h = 0; h < 120; h++) {
                if (e.playersWithChips() < 2) {
                    for (PokerEngine.Player p : e.players) p.stack = 1000; // recarrega mesa
                }
                int totalBefore = 0;
                for (PokerEngine.Player p : e.players) totalBefore += p.stack;
                e.startHand();
                int guard = 0;
                while (!e.handOver) {
                    check(e.actor >= 0, "ator válido durante a mão");
                    BotBrain.Decision d = BotBrain.decide(e, e.actor, difficulty, rng);
                    e.act(d.action, d.raiseTo); // lança exceção se ilegal
                    check(++guard < 500, "mão termina");
                }
                int totalAfter = 0;
                for (PokerEngine.Player p : e.players) {
                    check(p.stack >= 0, "stack nunca negativo");
                    totalAfter += p.stack;
                }
                check(totalAfter == totalBefore, "conservação de fichas: " + totalBefore + " -> " + totalAfter);
                hands++;
            }
        }
        check(hands == 360, "360 mãos simuladas");
    }

    private static void testSuggestion() {
        PokerEngine e = engine(3, 1000);
        stackDeck(e, "2c", "4c", "As", "3d", "5d", "Ah");
        e.startHand();
        BotBrain.Suggestion s = BotBrain.suggest(e, e.actor, new Random(1));
        check(s.title != null && s.body.contains("Equity"), "sugestão com equity");
        check(s.body.contains("Par de ás"), "descreve par de ases: " + s.body);
    }

    /** Geometria v1.2: mesa oval grande, lugares na borda sem caixas, sem
     *  sobreposições entre si nem com as comunitárias, nada cortado. */
    private static void testTableLayout() {
        float[][] sizes = {
                {320, 640}, {360, 800}, {393, 873}, {412, 915},   // telemóvel portrait
                {800, 1280}, {768, 1024},                          // tablet portrait
                {915, 412}, {873, 393}, {1280, 800},               // landscape / tablet
        };
        for (float[] sz : sizes) {
            for (int bots = 1; bots <= 5; bots++) {
                TableLayout l = TableLayout.compute(sz[0], sz[1], bots);
                String ctx = (int) sz[0] + "x" + (int) sz[1] + " bots=" + bots;
                check(l.table.inside(sz[0], sz[1]), ctx + ": mesa dentro do ecrã");
                check(l.table.width() >= sz[0] * 0.55f, ctx + ": mesa bem visível (largura)");
                check(l.table.height() >= sz[1] * 0.38f, ctx + ": mesa bem visível (altura)");
                check(l.boardZone.inside(sz[0], sz[1]), ctx + ": comunitárias dentro do ecrã");
                check(l.heroPanel.inside(sz[0], sz[1]), ctx + ": herói dentro do ecrã");
                check(l.heroPlate.inside(sz[0], sz[1]), ctx + ": placa do herói dentro do ecrã");
                check(l.controlsLeft >= 0 && l.controlsLeft + l.controlsWidth <= sz[0],
                        ctx + ": controlos dentro do ecrã");
                check(l.controlsTop >= l.heroPlate.bottom && l.controlsBottom - l.controlsTop >= 179,
                        ctx + ": zona de controlos com altura para tudo");
                // v1.3: botões rápidos com ALL-IN sempre na geometria, sem cortes
                check(l.quickRow.inside(sz[0], sz[1]) && l.quickRow.height() >= 32,
                        ctx + ": linha Mín/½ pote/Pote/ALL-IN visível");
                check(l.infoRow.inside(sz[0], sz[1]) && l.sliderZone.inside(sz[0], sz[1])
                        && l.actionRow.inside(sz[0], sz[1]),
                        ctx + ": info/slider/ações dentro do ecrã");
                check(l.infoRow.bottom <= l.quickRow.top
                        && l.quickRow.bottom < l.raisePillCy
                        && l.raisePillCy < l.sliderZone.top
                        && l.sliderZone.bottom <= l.actionRow.top
                        && l.actionRow.bottom <= l.controlsBottom,
                        ctx + ": pilha de controlos ordenada sem sobreposições");
                check(l.actionRow.height() >= 46 && l.quickRow.width() >= 240,
                        ctx + ": botões de ação e rápidos tocáveis");
                check(l.boardCardW >= 36, ctx + ": cartas comunitárias legíveis");
                check(l.heroCardW >= 54, ctx + ": cartas do herói legíveis");
                check(l.potCy < l.boardZone.top && l.eventCy > l.boardZone.bottom,
                        ctx + ": pote/evento fora das comunitárias");
                for (int i = 0; i < bots; i++) {
                    TableLayout.Seat a = l.seats[i];
                    check(a.box.inside(sz[0], sz[1]), ctx + ": lugar " + i + " dentro do ecrã");
                    check(a.plate.inside(sz[0], sz[1]), ctx + ": placa " + i + " dentro do ecrã");
                    check(a.cards.inside(sz[0], sz[1]), ctx + ": cartas " + i + " dentro do ecrã");
                    check(a.avatarR >= 17, ctx + ": avatar " + i + " legível");
                    check(a.plate.width() >= 84 && a.plate.height() >= 34,
                            ctx + ": placa " + i + " legível");
                    check(!a.box.overlaps(l.boardZone), ctx + ": lugar " + i + " não tapa comunitárias");
                    check(!a.box.overlaps(l.heroPanel), ctx + ": lugar " + i + " não tapa o herói");
                    check(a.betRect().inside(sz[0], sz[1]), ctx + ": aposta " + i + " dentro do ecrã");
                    check(!a.betRect().overlaps(l.boardZone), ctx + ": aposta " + i + " fora do centro");
                    check(!a.betRect().overlaps(a.box), ctx + ": aposta " + i + " fora do próprio lugar");
                    for (int j = i + 1; j < bots; j++) {
                        check(!a.box.overlaps(l.seats[j].box),
                                ctx + ": lugares " + i + "/" + j + " sem sobreposição");
                        check(!a.betRect().overlaps(l.seats[j].box),
                                ctx + ": aposta " + i + " não tapa lugar " + j);
                        check(!l.seats[j].betRect().overlaps(a.box),
                                ctx + ": aposta " + j + " não tapa lugar " + i);
                    }
                }
            }
        }
    }

    /** Geometria das cartas v1.4: pips nunca por cima dos índices dos cantos,
     *  em todos os valores e tamanhos usados (herói, comunitárias, showdown,
     *  menu). Caixas conservadoras de CardArt, as mesmas do desenho. */
    private static void testCardArt() {
        // larguras dp: showdown mini, comunitárias 36..60, herói 54..82, menu 84
        float[] widths = {23.4f, 28f, 35f, 36f, 44f, 52f, 60f, 54f, 68f, 82f, 84f};
        for (float wdp : widths) {
            float hdp = wdp * 1.4f;
            boolean small = wdp < 36;
            for (int rank = 2; rank <= 14; rank++) {
                String ctx = "carta " + rank + " w=" + wdp;
                float[] tl = CardArt.indexBoxTL(wdp, hdp, rank);
                float[] br = CardArt.indexBoxBR(wdp, hdp, rank);
                check(tl[0] >= 0 && tl[1] >= 0 && tl[2] < 0.5f && tl[3] < 0.5f,
                        ctx + ": índice TL dentro do canto");
                check(br[2] <= 1f && br[3] <= 1f && br[0] > 0.5f && br[1] > 0.5f,
                        ctx + ": índice BR dentro do canto");
                if (rank >= 2 && rank <= 10 && !small) {
                    float[][] pips = CardArt.pips(rank);
                    check(pips.length == rank, ctx + ": número de pips");
                    float size = CardArt.pipSize(hdp, rank);
                    for (int i = 0; i < pips.length; i++) {
                        float[] box = CardArt.pipBox(pips[i][0], pips[i][1], size, wdp, hdp);
                        check(box[0] > 0.02f && box[2] < 0.98f && box[1] > 0.02f && box[3] < 0.98f,
                                ctx + ": pip " + i + " dentro da carta");
                        check(!CardArt.intersects(box, tl),
                                ctx + ": pip " + i + " fora do índice superior");
                        check(!CardArt.intersects(box, br),
                                ctx + ": pip " + i + " fora do índice inferior");
                        for (int j = i + 1; j < pips.length; j++) {
                            // centros afastados: sem confusão entre pips vizinhos
                            float dx = (pips[i][0] - pips[j][0]) * wdp;
                            float dy = (pips[i][1] - pips[j][1]) * hdp;
                            check(Math.hypot(dx, dy) >= size * 0.85f,
                                    ctx + ": pips " + i + "/" + j + " afastados");
                        }
                    }
                }
                if (small && rank <= 10) {
                    float[] box = CardArt.pipBox(CardArt.smallSuitX(rank),
                            CardArt.SMALL_BASELINE - 0.32f * CardArt.smallSuitSize(hdp, rank) / hdp,
                            CardArt.smallSuitSize(hdp, rank), wdp, hdp);
                    check(!CardArt.intersects(box, tl),
                            ctx + ": naipe central pequeno fora do índice");
                    check(box[2] < 0.98f && box[3] < 0.98f,
                            ctx + ": naipe central pequeno dentro da carta");
                }
                if (rank == 14 && !small) {
                    float r = CardArt.ACE_RING_R;
                    float[] ring = {0.5f - r, 0.5f - r * wdp / hdp, 0.5f + r, 0.5f + r * wdp / hdp};
                    check(!CardArt.intersects(ring, tl) && !CardArt.intersects(ring, br),
                            ctx + ": anel do ás fora dos índices");
                }
                if (rank >= 11 && rank <= 13 && !small) {
                    float[] frame = CardArt.faceFrame();
                    check(!CardArt.intersects(frame, tl) && !CardArt.intersects(frame, br),
                            ctx + ": moldura da figura fora dos índices");
                }
            }
        }
    }
}
