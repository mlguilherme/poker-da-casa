package pt.marcio.pokerdacasa;

/**
 * Geometria do desenho das cartas (sem Android, testável na JVM).
 * Coordenadas em frações da carta: x 0..1 da largura, y 0..1 da altura.
 *
 * Regra v1.4 (pedido do Marcio): os pips mantêm o estilo, mas nunca ficam
 * por cima dos índices dos cantos (valor + naipe pequeno). Os pips vivem
 * na área central; as caixas dos índices ficam sempre livres.
 */
public final class CardArt {
    private CardArt() { }

    // Índices dos cantos
    public static final float INDEX_X = 0.07f;          // x do índice (fração da largura)
    public static final float RANK_BASELINE = 0.185f;   // baseline do valor (fração da altura)
    public static final float SUIT_BASELINE = 0.335f;   // baseline do naipe pequeno

    /** Tamanho do valor do índice em dp. O "10" é mais estreito para caber. */
    public static float indexRankSize(float wdp, int rank) {
        if (rank == 10) return Math.max(7f, wdp * 0.19f);
        return Math.max(9f, wdp * 0.26f);
    }

    public static float indexSuitSize(float wdp, int rank) {
        return indexRankSize(wdp, rank) * 0.78f;
    }

    /**
     * Caixa conservadora do índice superior esquerdo {l, t, r, b} em frações.
     * Largura do valor: 0,62em por caráter (negrito); naipe: 0,95em.
     * Altura: 0,88em acima da baseline, 0,28em abaixo.
     */
    public static float[] indexBoxTL(float wdp, float hdp, int rank) {
        float rankSize = indexRankSize(wdp, rank);
        float suitSize = indexSuitSize(wdp, rank);
        float chars = rank == 10 ? 2f : 1f;
        float right = INDEX_X + Math.max(chars * 0.62f * rankSize, 0.95f * suitSize) / wdp;
        float top = RANK_BASELINE - 0.88f * rankSize / hdp;
        float bottom = SUIT_BASELINE + 0.28f * suitSize / hdp;
        return new float[]{0.03f, Math.max(0.005f, top), right, bottom};
    }

    /** Caixa do índice inferior direito: espelho 180° da superior esquerda. */
    public static float[] indexBoxBR(float wdp, float hdp, int rank) {
        float[] tl = indexBoxTL(wdp, hdp, rank);
        return new float[]{1f - tl[2], 1f - tl[3], 1f - tl[0], 1f - tl[1]};
    }

    /** Tamanho dos pips em dp, ajustado ao valor (mais pips = mais pequenos). */
    public static float pipSize(float hdp, int rank) {
        switch (rank) {
            case 2: return hdp * 0.160f;
            case 9: return hdp * 0.140f;
            case 10: return hdp * 0.125f;
            default: return hdp * 0.155f;
        }
    }

    /**
     * Posições dos pips {x, y, rodado} para valores 2..10; y é o centro do pip.
     * Colunas laterais afastadas dos índices: 0,385/0,615 (9: 0,375/0,625;
     * 10: 0,405/0,595, porque o índice "10" é mais largo).
     */
    public static float[][] pips(int rank) {
        float c = 0.50f;
        float l = rank == 9 ? 0.375f : rank == 10 ? 0.405f : 0.385f;
        float r = 1f - l;
        switch (rank) {
            case 2: return new float[][]{{c, 0.22f, 0}, {c, 0.78f, 1}};
            case 3: return new float[][]{{c, 0.22f, 0}, {c, 0.50f, 0}, {c, 0.78f, 1}};
            case 4: return new float[][]{{l, 0.22f, 0}, {r, 0.22f, 0}, {l, 0.78f, 1}, {r, 0.78f, 1}};
            case 5: return new float[][]{{l, 0.22f, 0}, {r, 0.22f, 0}, {c, 0.50f, 0},
                    {l, 0.78f, 1}, {r, 0.78f, 1}};
            case 6: return new float[][]{{l, 0.22f, 0}, {r, 0.22f, 0}, {l, 0.50f, 0},
                    {r, 0.50f, 0}, {l, 0.78f, 1}, {r, 0.78f, 1}};
            case 7: return new float[][]{{l, 0.22f, 0}, {r, 0.22f, 0}, {c, 0.36f, 0},
                    {l, 0.50f, 0}, {r, 0.50f, 0}, {l, 0.78f, 1}, {r, 0.78f, 1}};
            case 8: return new float[][]{{l, 0.22f, 0}, {r, 0.22f, 0}, {c, 0.36f, 0},
                    {l, 0.50f, 0}, {r, 0.50f, 0}, {c, 0.64f, 1}, {l, 0.78f, 1}, {r, 0.78f, 1}};
            case 9: return new float[][]{{l, 0.20f, 0}, {r, 0.20f, 0}, {l, 0.40f, 0},
                    {r, 0.40f, 0}, {c, 0.50f, 0}, {l, 0.60f, 1}, {r, 0.60f, 1},
                    {l, 0.80f, 1}, {r, 0.80f, 1}};
            default: return new float[][]{{l, 0.20f, 0}, {r, 0.20f, 0}, {c, 0.30f, 0},
                    {l, 0.40f, 0}, {r, 0.40f, 0}, {l, 0.60f, 1}, {r, 0.60f, 1},
                    {c, 0.70f, 1}, {l, 0.80f, 1}, {r, 0.80f, 1}};
        }
    }

    /**
     * Caixa conservadora de um pip centrado em (x, y): meia largura 0,52em,
     * meia altura 0,60em (o desenho centra o glifo com baseline y + 0,32em,
     * rodado ou não a caixa é a mesma).
     */
    public static float[] pipBox(float x, float y, float sizeDp, float wdp, float hdp) {
        float hw = 0.52f * sizeDp / wdp;
        float hh = 0.60f * sizeDp / hdp;
        return new float[]{x - hw, y - hh, x + hw, y + hh};
    }

    // Ás: anel dourado e naipe central grande, sem tocar nos índices.
    public static final float ACE_RING_R = 0.23f;       // raio, fração da largura
    public static float aceSuitSize(float hdp) { return hdp * 0.40f; }
    public static final float ACE_BASELINE = 0.68f;     // fração da altura

    // Figuras J/Q/K: moldura central afastada dos índices.
    public static float[] faceFrame() {
        return new float[]{0.27f, 0.14f, 0.73f, 0.86f};
    }

    // Cartas pequenas (showdown): naipe central deslocado dos índices.
    public static final float SMALL_BASELINE = 0.65f;
    /** O "10" tem índice mais largo: naipe central mais pequeno e à direita. */
    public static float smallSuitX(int rank) { return rank == 10 ? 0.68f : 0.63f; }
    public static float smallSuitSize(float hdp, int rank) {
        return hdp * (rank == 10 ? 0.30f : 0.36f);
    }

    public static boolean intersects(float[] a, float[] b) {
        return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
    }
}
