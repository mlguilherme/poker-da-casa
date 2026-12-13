package pt.marcio.pokerdacasa;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Motor de Texas Hold'em No Limit, sem dependências Android.
 * Blinds, dealer rotativo, raise mínimo, all-ins, side pots, split pots,
 * devolução de aposta não igualada e showdown com avaliação de 7 cartas.
 */
public final class PokerEngine {

    public enum Action { FOLD, CHECK, CALL, RAISE_TO, ALL_IN }

    public static final class Player {
        public final String name;
        public final boolean bot;
        public int stack;
        public Card[] hole = new Card[2];
        public boolean inHand;     // recebeu cartas nesta mão
        public boolean folded;
        public boolean allIn;
        public int bet;            // aposta nesta ronda
        public int totalBet;       // total apostado na mão
        public String lastAction = "";
        // perfil do bot (0..1)
        public double looseness = 0.5;
        public double aggression = 0.5;
        boolean actedThisRound;
        boolean canRaise = true;

        Player(String name, boolean bot, int stack) {
            this.name = name; this.bot = bot; this.stack = stack;
        }
        public boolean active() { return inHand && !folded; }
        public boolean canAct() { return active() && !allIn && stack > 0; }
    }

    /** Um pote (principal ou lateral) já atribuído no fim da mão. */
    public static final class PotResult {
        public final int amount;
        public final List<Integer> winners = new ArrayList<>();
        public final String handName; // nome da mão vencedora ("" se vitória por desistência)
        PotResult(int amount, String handName) { this.amount = amount; this.handName = handName; }
    }

    public final List<Player> players = new ArrayList<>();
    public final int smallBlind;
    public final int bigBlind;
    public final List<Card> board = new ArrayList<>();
    public final List<PotResult> results = new ArrayList<>();
    public final List<String> events = new ArrayList<>();

    public int dealer = -1;
    public int street = 0;          // 0 pré-flop, 1 flop, 2 turn, 3 river, 4 fim
    public int actor = -1;          // quem tem de agir (-1 = ninguém)
    public int currentBet = 0;
    public int minRaise = 0;
    public boolean handOver = true;
    public int handNumber = 0;
    /** Cartas da mão vencedora no showdown (ids), para destacar na UI. */
    public final List<Integer> winningCardIds = new ArrayList<>();
    /** Nome da mão de cada jogador no showdown (null se não revelou). */
    public String[] showdownNames = new String[0];
    public int totalPotAwarded = 0;

    private final Random rng;
    private List<Card> deck = new ArrayList<>();
    private List<Card> stackedDeck; // só para testes
    private boolean[] pending = new boolean[0];

    public PokerEngine(String[] names, boolean[] bots, int startingStack,
                       int smallBlind, int bigBlind, Random rng) {
        this.smallBlind = smallBlind;
        this.bigBlind = bigBlind;
        this.rng = rng;
        for (int i = 0; i < names.length; i++) players.add(new Player(names[i], bots[i], startingStack));
        pending = new boolean[players.size()];
    }

    // ---------- consultas ----------
    public int potTotal() {
        int s = 0;
        for (Player p : players) s += p.totalBet;
        return s;
    }

    public int toCall(int idx) { return Math.max(0, currentBet - players.get(idx).bet); }

    public int activeCount() {
        int n = 0;
        for (Player p : players) if (p.active()) n++;
        return n;
    }

    public int playersWithChips() {
        int n = 0;
        for (Player p : players) if (p.stack > 0) n++;
        return n;
    }

    public boolean canCheck(int idx) { return toCall(idx) == 0; }

    /** Valor mínimo para subir (raise to), sem contar all-in por menos. */
    public int minRaiseTo(int idx) { return currentBet + minRaise; }

    public int maxRaiseTo(int idx) {
        Player p = players.get(idx);
        return p.bet + p.stack;
    }

    public boolean canRaise(int idx) {
        Player p = players.get(idx);
        if (!p.canAct() || !p.canRaise) return false;
        if (maxRaiseTo(idx) <= currentBet) return false; // só consegue igualar ou menos
        // tem de haver adversário ativo com fichas para responder
        for (int i = 0; i < players.size(); i++) {
            if (i == idx) continue;
            Player q = players.get(i);
            if (q.active() && q.stack > 0) return true;
        }
        return false;
    }

    public String streetName() {
        switch (street) {
            case 0: return "Pré-flop";
            case 1: return "Flop";
            case 2: return "Turn";
            case 3: return "River";
            default: return "Showdown";
        }
    }

    public void addChips(int idx, int amount) { players.get(idx).stack += amount; }

    /** Gancho de testes: próximas cartas a sair, pela ordem indicada. */
    public void stackDeck(List<Card> topFirst) { stackedDeck = new ArrayList<>(topFirst); }

    // ---------- início da mão ----------
    public void startHand() {
        board.clear();
        results.clear();
        winningCardIds.clear();
        events.clear();
        totalPotAwarded = 0;
        street = 0;
        handOver = false;
        handNumber++;
        showdownNames = new String[players.size()];
        for (Player p : players) {
            p.inHand = p.stack > 0;
            p.folded = false;
            p.allIn = false;
            p.bet = 0;
            p.totalBet = 0;
            p.hole = new Card[2];
            p.lastAction = "";
            p.actedThisRound = false;
            p.canRaise = true;
        }
        if (playersWithChips() < 2) { handOver = true; actor = -1; return; }

        // dealer avança para o próximo jogador com fichas
        dealer = nextWithChips(dealer);
        int n = players.size();
        boolean headsUp = countInHand() == 2;
        int sbIdx = headsUp ? dealer : nextInHand(dealer);
        int bbIdx = nextInHand(sbIdx);

        deck = stackedDeck != null ? stackedDeck : HandEval.shuffledDeck(rng);
        stackedDeck = null;
        // distribuição: 2 voltas a partir do jogador à esquerda do dealer
        int start = nextInHand(dealer);
        for (int round = 0; round < 2; round++) {
            int i = start;
            for (int k = 0; k < countInHand(); k++) {
                players.get(i).hole[round] = draw();
                i = nextInHand(i);
            }
        }
        postBlind(sbIdx, smallBlind, "Blind pequeno");
        postBlind(bbIdx, bigBlind, "Blind grande");
        currentBet = Math.max(players.get(sbIdx).bet, players.get(bbIdx).bet);
        minRaise = bigBlind;
        for (int i = 0; i < n; i++) pending[i] = players.get(i).canAct();
        events.add("Mão " + handNumber + " · blinds " + smallBlind + "/" + bigBlind);
        int first = headsUp ? dealer : nextInHand(bbIdx);
        actor = firstPendingFrom(first);
        if (actor < 0) advanceIfNeeded(); // blinds all-in: corre o board
    }

    private void postBlind(int idx, int amount, String label) {
        Player p = players.get(idx);
        int pay = Math.min(amount, p.stack);
        p.stack -= pay;
        p.bet += pay;
        p.totalBet += pay;
        if (p.stack == 0) p.allIn = true;
        p.lastAction = label + " " + pay + (p.allIn ? " (all-in)" : "");
    }

    // ---------- ações ----------
    public void act(Action action, int raiseTo) {
        if (handOver || actor < 0) throw new IllegalStateException("sem ator");
        int idx = actor;
        Player p = players.get(idx);
        int call = toCall(idx);
        switch (action) {
            case FOLD:
                p.folded = true;
                p.lastAction = "Desistiu";
                pending[idx] = false;
                events.add(p.name + " desistiu");
                break;
            case CHECK:
                if (call > 0) throw new IllegalArgumentException("não pode passar, deve " + call);
                p.lastAction = "Passou";
                pending[idx] = false;
                break;
            case CALL: {
                int pay = Math.min(call, p.stack);
                payChips(p, pay);
                p.lastAction = p.allIn ? "All-in " + p.bet : "Igualou " + p.bet;
                pending[idx] = false;
                events.add(p.name + " igualou para " + p.bet);
                break;
            }
            case ALL_IN:
                raiseTo = maxRaiseTo(idx);
                // cai para a lógica de subida/igualada abaixo
                if (raiseTo <= currentBet) { actAsCallAllIn(idx); break; }
                doRaise(idx, raiseTo);
                break;
            case RAISE_TO:
                if (!canRaise(idx)) throw new IllegalArgumentException("não pode subir");
                if (raiseTo > maxRaiseTo(idx)) raiseTo = maxRaiseTo(idx);
                boolean allInRaise = raiseTo == maxRaiseTo(idx);
                if (raiseTo < minRaiseTo(idx) && !allInRaise)
                    throw new IllegalArgumentException("subida mínima é " + minRaiseTo(idx));
                if (raiseTo <= currentBet) throw new IllegalArgumentException("subida tem de passar " + currentBet);
                doRaise(idx, raiseTo);
                break;
        }
        p.actedThisRound = true;
        advanceIfNeeded();
    }

    private void actAsCallAllIn(int idx) {
        Player p = players.get(idx);
        payChips(p, p.stack);
        p.lastAction = "All-in " + p.bet;
        pending[idx] = false;
        events.add(p.name + " foi all-in com " + p.bet);
    }

    private void doRaise(int idx, int raiseTo) {
        Player p = players.get(idx);
        int raiseSize = raiseTo - currentBet;
        payChips(p, raiseTo - p.bet);
        boolean fullRaise = raiseSize >= minRaise;
        currentBet = raiseTo;
        p.lastAction = p.allIn ? "All-in " + raiseTo
                : (raiseSize == minRaise && street == 0 && raiseTo == bigBlind * 2 ? "Subiu para " : "Subiu para ") + raiseTo;
        events.add(p.name + (p.allIn ? " foi all-in para " : " subiu para ") + raiseTo);
        pending[idx] = false;
        if (fullRaise) {
            minRaise = raiseSize;
            for (int i = 0; i < players.size(); i++) {
                Player q = players.get(i);
                q.canRaise = true;
                if (i != idx && q.canAct()) pending[i] = true;
            }
        } else {
            // subida incompleta (all-in curto): quem já agiu só pode igualar/desistir
            for (int i = 0; i < players.size(); i++) {
                if (i == idx) continue;
                Player q = players.get(i);
                if (q.canAct() && q.bet < currentBet) {
                    pending[i] = true;
                    if (q.actedThisRound) q.canRaise = false;
                }
            }
        }
    }

    private void payChips(Player p, int amount) {
        p.stack -= amount;
        p.bet += amount;
        p.totalBet += amount;
        if (p.stack == 0) p.allIn = true;
    }

    // ---------- fluxo ----------
    private void advanceIfNeeded() {
        while (true) {
            if (activeCount() <= 1) { finishByFold(); return; }
            int next = firstPendingFrom(actor + 1);
            if (next >= 0) { actor = next; return; }
            // ronda de apostas terminada
            if (street >= 3) { finishShowdown(); return; }
            nextStreet();
            // se ninguém (ou só um) pode apostar, corre o board até ao fim
            int canAct = 0;
            for (Player p : players) if (p.canAct()) canAct++;
            if (canAct <= 1) {
                for (int i = 0; i < pending.length; i++) pending[i] = false;
                continue;
            }
            actor = firstPendingFrom(dealer + 1);
            if (actor >= 0) return;
        }
    }

    private void nextStreet() {
        street++;
        for (Player p : players) {
            p.bet = 0;
            p.actedThisRound = false;
            p.canRaise = true;
            if (p.active() && !p.allIn) p.lastAction = "";
        }
        currentBet = 0;
        minRaise = bigBlind;
        if (street == 1) { board.add(draw()); board.add(draw()); board.add(draw()); }
        else board.add(draw());
        for (int i = 0; i < players.size(); i++) pending[i] = players.get(i).canAct();
        events.add(streetName() + ": " + boardString());
    }

    public String boardString() {
        StringBuilder sb = new StringBuilder();
        for (Card c : board) { if (sb.length() > 0) sb.append(' '); sb.append(c); }
        return sb.toString();
    }

    private Card draw() {
        if (deck.isEmpty()) throw new IllegalStateException("baralho vazio");
        return deck.remove(0);
    }

    // ---------- fim da mão ----------
    private void refundUncalled() {
        int max = 0, second = 0, maxIdx = -1;
        for (int i = 0; i < players.size(); i++) {
            int t = players.get(i).totalBet;
            if (t > max) { second = max; max = t; maxIdx = i; }
            else if (t > second) second = t;
        }
        if (maxIdx >= 0 && max > second) {
            Player p = players.get(maxIdx);
            int refund = max - second;
            p.stack += refund;
            p.totalBet -= refund;
            if (p.stack > 0) p.allIn = false;
        }
    }

    /** Camadas de pote: [valor, elegíveis...] a partir das contribuições. */
    private List<int[]> potLayers() {
        List<Integer> levels = new ArrayList<>();
        for (Player p : players) if (p.totalBet > 0 && !levels.contains(p.totalBet)) levels.add(p.totalBet);
        Collections.sort(levels);
        List<int[]> layers = new ArrayList<>();
        int prev = 0;
        for (int level : levels) {
            int contributors = 0;
            List<Integer> eligible = new ArrayList<>();
            for (int i = 0; i < players.size(); i++) {
                Player p = players.get(i);
                if (p.totalBet >= level) {
                    contributors++;
                    if (!p.folded) eligible.add(i);
                }
            }
            int amount = (level - prev) * contributors;
            prev = level;
            if (amount <= 0) continue;
            if (eligible.isEmpty() && !layers.isEmpty()) {
                layers.get(layers.size() - 1)[0] += amount; // fichas de quem desistiu ficam no pote
            } else if (!layers.isEmpty() && sameEligible(layers.get(layers.size() - 1), eligible)) {
                layers.get(layers.size() - 1)[0] += amount; // mesma elegibilidade: um só pote
            } else {
                int[] layer = new int[1 + eligible.size()];
                layer[0] = amount;
                for (int i = 0; i < eligible.size(); i++) layer[1 + i] = eligible.get(i);
                layers.add(layer);
            }
        }
        return layers;
    }

    private boolean sameEligible(int[] layer, List<Integer> eligible) {
        if (layer.length - 1 != eligible.size()) return false;
        for (int i = 0; i < eligible.size(); i++) if (layer[1 + i] != eligible.get(i)) return false;
        return true;
    }

    private void award(PotResult result) {
        int share = result.amount / result.winners.size();
        int remainder = result.amount - share * result.winners.size();
        // ficha ímpar para o vencedor mais próximo à esquerda do dealer
        List<Integer> ordered = new ArrayList<>(result.winners);
        final int nPlayers = players.size();
        final int dealerIdx = dealer;
        Collections.sort(ordered, new java.util.Comparator<Integer>() {
            @Override public int compare(Integer a, Integer b) {
                return Integer.compare((a - dealerIdx - 1 + nPlayers) % nPlayers,
                        (b - dealerIdx - 1 + nPlayers) % nPlayers);
            }
        });
        for (int w : result.winners) players.get(w).stack += share;
        for (int i = 0; i < remainder; i++) players.get(ordered.get(i)).stack += 1;
        totalPotAwarded += result.amount;
        results.add(result);
    }

    private void finishByFold() {
        refundUncalled();
        int winner = -1;
        for (int i = 0; i < players.size(); i++) if (players.get(i).active()) winner = i;
        int amount = potTotal();
        PotResult r = new PotResult(amount, "");
        r.winners.add(winner);
        award(r);
        players.get(winner).lastAction = "Ganhou " + amount;
        events.add(players.get(winner).name + " ganhou " + amount + " (todos desistiram)");
        endHand();
    }

    private void finishShowdown() {
        // completa o board se ainda faltarem cartas (all-ins)
        while (board.size() < 5) board.add(draw());
        street = 4;
        refundUncalled();
        long[] scores = new long[players.size()];
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            if (!p.active()) continue;
            Card[] seven = new Card[7];
            seven[0] = p.hole[0]; seven[1] = p.hole[1];
            for (int k = 0; k < 5; k++) seven[2 + k] = board.get(k);
            HandEval.Result res = HandEval.evaluate(seven);
            scores[i] = res.score;
            showdownNames[i] = res.name();
        }
        for (int[] layer : potLayers()) {
            long best = -1;
            for (int k = 1; k < layer.length; k++) best = Math.max(best, scores[layer[k]]);
            PotResult r = new PotResult(layer[0], HandEval.categoryName(HandEval.categoryOf(best)));
            for (int k = 1; k < layer.length; k++) if (scores[layer[k]] == best) r.winners.add(layer[k]);
            award(r);
            for (int w : r.winners) {
                Player p = players.get(w);
                Card[] seven = new Card[7];
                seven[0] = p.hole[0]; seven[1] = p.hole[1];
                for (int k = 0; k < 5; k++) seven[2 + k] = board.get(k);
                for (Card c : HandEval.evaluate(seven).best5)
                    if (!winningCardIds.contains(c.id())) winningCardIds.add(c.id());
            }
            StringBuilder sb = new StringBuilder();
            for (int w : r.winners) { if (sb.length() > 0) sb.append(" e "); sb.append(players.get(w).name); }
            events.add(sb + " ganhou " + layer[0] + " com " + r.handName);
        }
        endHand();
    }

    private void endHand() {
        handOver = true;
        actor = -1;
        for (Player p : players) { p.bet = 0; }
        currentBet = 0;
    }

    // ---------- navegação ----------
    private int countInHand() {
        int n = 0;
        for (Player p : players) if (p.inHand) n++;
        return n;
    }

    private int nextWithChips(int from) {
        int n = players.size();
        for (int k = 1; k <= n; k++) {
            int i = ((from + k) % n + n) % n;
            if (players.get(i).stack > 0) return i;
        }
        return -1;
    }

    private int nextInHand(int from) {
        int n = players.size();
        for (int k = 1; k <= n; k++) {
            int i = ((from + k) % n + n) % n;
            if (players.get(i).inHand) return i;
        }
        return from;
    }

    private int firstPendingFrom(int from) {
        int n = players.size();
        for (int k = 0; k < n; k++) {
            int i = ((from + k) % n + n) % n;
            if (pending[i] && players.get(i).canAct()) return i;
        }
        return -1;
    }

    /** Equity do jogador contra os adversários ainda na mão. */
    public double equityFor(int idx, int iterations, Random rng) {
        int opponents = 0;
        for (int i = 0; i < players.size(); i++)
            if (i != idx && players.get(i).active()) opponents++;
        return HandEval.equity(players.get(idx).hole, board.toArray(new Card[0]),
                opponents, iterations, rng);
    }
}
