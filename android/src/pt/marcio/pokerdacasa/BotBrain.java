package pt.marcio.pokerdacasa;

import java.util.Random;

/**
 * Decisões dos bots e sugestões para o Marcio.
 * Baseadas em equity (Monte Carlo), pot odds, posição e perfil do bot.
 * Os bots nunca veem as cartas escondidas dos adversários.
 */
public final class BotBrain {
    private BotBrain() { }

    public static final int FACIL = 0, NORMAL = 1, DIFICIL = 2;

    public static final class Decision {
        public final PokerEngine.Action action;
        public final int raiseTo;
        Decision(PokerEngine.Action a, int r) { action = a; raiseTo = r; }
    }

    public static Decision decide(PokerEngine e, int idx, int difficulty, Random rng) {
        PokerEngine.Player p = e.players.get(idx);
        int toCall = e.toCall(idx);
        int pot = e.potTotal();
        int iterations = difficulty == FACIL ? 120 : difficulty == NORMAL ? 350 : 700;
        double equity = e.equityFor(idx, iterations, rng);
        double loose = p.looseness;       // 0 apertado .. 1 solto
        double agg = p.aggression;        // 0 passivo .. 1 agressivo
        // posição tardia (perto do dealer) joga mais mãos
        int n = e.players.size();
        int distFromDealer = ((idx - e.dealer) % n + n) % n;
        boolean late = distFromDealer >= n - 2 || idx == e.dealer;
        double posBonus = late ? 0.04 : 0.0;
        double strength = equity + posBonus + (loose - 0.5) * 0.10;

        // bots fáceis cometem erros de vez em quando
        if (difficulty == FACIL && rng.nextDouble() < 0.14) {
            if (toCall == 0) return new Decision(PokerEngine.Action.CHECK, 0);
            if (toCall <= e.bigBlind * 2 && rng.nextBoolean())
                return new Decision(PokerEngine.Action.CALL, 0);
            return new Decision(PokerEngine.Action.FOLD, 0);
        }

        int stackBB = p.stack / Math.max(1, e.bigBlind);
        // stack curto: push ou fold
        if (stackBB <= 10 && toCall > 0) {
            double chen = HandEval.chenStrength(p.hole);
            if (strength > 0.42 || (e.street == 0 && chen > 0.38))
                return new Decision(PokerEngine.Action.ALL_IN, 0);
            if (toCall <= e.bigBlind && strength > 0.30)
                return new Decision(PokerEngine.Action.CALL, 0);
            return new Decision(PokerEngine.Action.FOLD, 0);
        }

        double bluffChance = difficulty == DIFICIL ? 0.07 + agg * 0.06
                : difficulty == NORMAL ? 0.03 + agg * 0.03 : 0.01;
        boolean bluff = rng.nextDouble() < bluffChance && e.street >= 1;

        if (toCall == 0) {
            double betThreshold = 0.60 - agg * 0.14 - (difficulty == DIFICIL ? 0.03 : 0);
            if ((strength > betThreshold || bluff) && e.canRaise(idx)) {
                int size = betSize(e, idx, pot, strength, agg, rng);
                return raiseDecision(e, idx, size);
            }
            return new Decision(PokerEngine.Action.CHECK, 0);
        }

        double potOdds = (double) toCall / (pot + toCall);
        double callFactor = difficulty == FACIL ? 0.72 : difficulty == NORMAL ? 0.95 : 1.05;
        double raiseThreshold = 0.74 - agg * 0.12;
        if (strength > raiseThreshold && e.canRaise(idx) && rng.nextDouble() < 0.35 + agg * 0.6) {
            int size = e.currentBet + betSize(e, idx, pot + toCall, strength, agg, rng);
            return raiseDecision(e, idx, size);
        }
        if (bluff && e.canRaise(idx) && toCall <= pot / 2) {
            return raiseDecision(e, idx, e.currentBet + Math.max(e.minRaise, pot * 2 / 3));
        }
        if (strength > potOdds * callFactor + 0.02) {
            // igualar all-in exige mais força
            if (toCall >= p.stack && strength < potOdds + 0.08)
                return new Decision(PokerEngine.Action.FOLD, 0);
            return new Decision(PokerEngine.Action.CALL, 0);
        }
        // defesa barata pré-flop nos blinds
        if (e.street == 0 && toCall <= e.bigBlind && strength > 0.22 + (1 - loose) * 0.1)
            return new Decision(PokerEngine.Action.CALL, 0);
        return new Decision(PokerEngine.Action.FOLD, 0);
    }

    private static int betSize(PokerEngine e, int idx, int pot, double strength,
                               double agg, Random rng) {
        double frac = 0.45 + rng.nextDouble() * 0.4 + (strength > 0.85 ? 0.25 : 0) + agg * 0.1;
        int size = (int) Math.round(pot * frac);
        size = Math.max(size, e.bigBlind);
        // arredonda a múltiplos do blind pequeno
        int unit = Math.max(1, e.smallBlind);
        size = Math.max(unit, (size / unit) * unit);
        return size;
    }

    private static Decision raiseDecision(PokerEngine e, int idx, int raiseTo) {
        int max = e.maxRaiseTo(idx);
        if (raiseTo >= max) return new Decision(PokerEngine.Action.ALL_IN, 0);
        raiseTo = Math.max(raiseTo, e.minRaiseTo(idx));
        if (raiseTo >= max) return new Decision(PokerEngine.Action.ALL_IN, 0);
        return new Decision(PokerEngine.Action.RAISE_TO, raiseTo);
    }

    // ---------- sugestão para o Marcio ----------
    public static final class Suggestion {
        public String title;
        public String body;
    }

    public static Suggestion suggest(PokerEngine e, int idx, Random rng) {
        PokerEngine.Player p = e.players.get(idx);
        Suggestion s = new Suggestion();
        double equity = e.equityFor(idx, 1200, rng);
        int toCall = e.toCall(idx);
        int pot = e.potTotal();
        String handDesc;
        int outs = -1;
        if (e.board.size() >= 3) {
            Card[] cards = new Card[2 + e.board.size()];
            cards[0] = p.hole[0]; cards[1] = p.hole[1];
            for (int i = 0; i < e.board.size(); i++) cards[2 + i] = e.board.get(i);
            HandEval.Result res = HandEval.evaluate(cards);
            handDesc = res.name();
            if (e.board.size() < 5) outs = countOuts(p.hole, e.board.toArray(new Card[0]), res.category);
        } else {
            handDesc = HandEval.holeDescription(p.hole);
        }
        StringBuilder b = new StringBuilder();
        b.append(handDesc).append(". Equity estimada: ")
                .append(Math.round(equity * 100)).append("% contra ")
                .append(Math.max(1, e.activeCount() - 1)).append(" adversário(s).");
        if (outs > 0) b.append(" Tens cerca de ").append(outs).append(" outs para melhorar.");
        if (toCall > 0) {
            double potOdds = (double) toCall / (pot + toCall);
            b.append(" Igualar custa ").append(toCall).append(" para um pote de ")
                    .append(pot).append(" (precisas de ~").append(Math.round(potOdds * 100)).append("%).");
            if (equity > 0.72 && e.canRaise(idx)) {
                s.title = "Sugestão: subir";
                b.append(" Mão forte: sobe para extrair valor, por exemplo para ")
                        .append(Math.min(e.maxRaiseTo(idx), e.currentBet + Math.max(e.minRaise, pot * 2 / 3)))
                        .append(".");
            } else if (equity > potOdds + 0.03) {
                s.title = "Sugestão: igualar";
                b.append(" A equity compensa o preço: iguala.");
            } else if (equity > potOdds - 0.05 && toCall <= e.bigBlind * 2) {
                s.title = "Sugestão: igualar (barato)";
                b.append(" Está no limite, mas o preço é baixo.");
            } else {
                s.title = "Sugestão: desistir";
                b.append(" A equity não compensa o preço: desiste e guarda as fichas.");
            }
        } else {
            if (equity > 0.62 && e.canRaise(idx)) {
                s.title = "Sugestão: apostar";
                b.append(" Estás à frente: aposta cerca de metade do pote (")
                        .append(Math.max(e.bigBlind, pot / 2)).append(") para valor.");
            } else if (equity > 0.45) {
                s.title = "Sugestão: passar";
                b.append(" Mão média: passa e vê a próxima carta de graça.");
            } else {
                s.title = "Sugestão: passar";
                b.append(" Mão fraca: passa; só continues se melhorar.");
            }
        }
        s.body = b.toString();
        return s;
    }

    /** Cartas por sair que sobem a categoria da mão atual. */
    static int countOuts(Card[] hole, Card[] board, int currentCategory) {
        boolean[] used = new boolean[52];
        for (Card c : hole) used[c.id()] = true;
        for (Card c : board) used[c.id()] = true;
        int outs = 0;
        Card[] cards = new Card[3 + board.length];
        cards[0] = hole[0]; cards[1] = hole[1];
        for (int i = 0; i < board.length; i++) cards[2 + i] = board[i];
        for (int id = 0; id < 52; id++) {
            if (used[id]) continue;
            cards[cards.length - 1] = Card.fromId(id);
            if (HandEval.evaluate(cards).category > currentCategory) outs++;
        }
        return outs;
    }
}
