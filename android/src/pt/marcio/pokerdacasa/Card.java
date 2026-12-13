package pt.marcio.pokerdacasa;

/** Carta de baralho normal: valor 2..14 (11=Valete,12=Dama,13=Rei,14=Ás), naipe 0..3. */
public final class Card {
    public static final int ESPADAS = 0, COPAS = 1, OUROS = 2, PAUS = 3;
    private static final String[] NAIPES = {"♠", "♥", "♦", "♣"};
    private static final String[] NAIPES_NOME = {"Espadas", "Copas", "Ouros", "Paus"};

    public final int rank; // 2..14
    public final int suit; // 0..3

    public Card(int rank, int suit) {
        this.rank = rank;
        this.suit = suit;
    }

    public int id() { return suit * 13 + (rank - 2); }

    public static Card fromId(int id) { return new Card(id % 13 + 2, id / 13); }

    public boolean red() { return suit == COPAS || suit == OUROS; }

    public String rankLabel() {
        switch (rank) {
            case 14: return "A";
            case 13: return "K";
            case 12: return "Q";
            case 11: return "J";
            default: return String.valueOf(rank);
        }
    }

    public String rankName() {
        switch (rank) {
            case 14: return "Ás";
            case 13: return "Rei";
            case 12: return "Dama";
            case 11: return "Valete";
            default: return String.valueOf(rank);
        }
    }

    public String suitSymbol() { return NAIPES[suit]; }
    public String suitName() { return NAIPES_NOME[suit]; }

    @Override public String toString() { return rankLabel() + NAIPES[suit]; }

    @Override public boolean equals(Object o) {
        if (!(o instanceof Card)) return false;
        Card c = (Card) o;
        return rank == c.rank && suit == c.suit;
    }

    @Override public int hashCode() { return id(); }
}
