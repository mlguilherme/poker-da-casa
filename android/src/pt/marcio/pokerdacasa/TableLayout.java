package pt.marcio.pokerdacasa;

/**
 * Geometria da mesa em dp, sem dependência de Android, para ser testável na JVM.
 *
 * Desenho v1.2: mesa oval clássica bem visível; cada adversário senta-se na
 * borda do oval como avatar circular pequeno, com duas cartas pequenas atrás
 * do avatar e uma placa compacta por baixo (nome + fichas, ação discreta).
 * Sem painéis/caixas grandes: o feltro e o centro (pote + comunitárias)
 * ficam livres. Garante lugares dentro do ecrã, sem se sobreporem entre si
 * nem às cartas comunitárias, em portrait, landscape e tablet.
 */
public final class TableLayout {

    public static final class Rect {
        public final float left, top, right, bottom;
        public Rect(float l, float t, float r, float b) { left = l; top = t; right = r; bottom = b; }
        public float width() { return right - left; }
        public float height() { return bottom - top; }
        public float centerX() { return (left + right) / 2f; }
        public float centerY() { return (top + bottom) / 2f; }
        public boolean overlaps(Rect o) {
            return left < o.right && right > o.left && top < o.bottom && bottom > o.top;
        }
        public boolean inside(float w, float h) {
            return left >= 0 && top >= 0 && right <= w && bottom <= h;
        }
    }

    public static final class Seat {
        public Rect box;          // união cartas+avatar+placa (só para testes; não se desenha)
        public Rect cards;        // zona das duas cartas pequenas atrás do avatar
        public Rect plate;        // placa compacta nome+fichas/ação por baixo do avatar
        public float avatarX, avatarY, avatarR;
        public float plateLine1Y; // nome + fichas
        public float plateLine2Y; // última ação / estado
        public float dealerX, dealerY;
        public float betX, betY;  // centro da ficha de aposta sobre o feltro
        public Rect betRect() { return new Rect(betX - 27, betY - 12, betX + 27, betY + 12); }
    }

    public final float widthDp, heightDp;
    public final boolean sidePanel;      // landscape: mesa à esquerda, controlos à direita
    public final Rect table;
    public final Rect boardZone;         // fila das 5 cartas comunitárias
    public final float boardCx, boardCy, boardCardW, boardCardH;
    public final float potCy, streetCy, eventCy;
    public final Seat[] seats;
    public final Rect heroPanel;         // união cartas+placa do herói (não se desenha caixa)
    public final Rect heroPlate;
    public final float heroCardCx, heroCardCy, heroCardW, heroCardH;
    public final float controlsLeft, controlsWidth, controlsTop, controlsBottom;
    // Pilha de controlos da vez do herói (v1.3): a linha de botões rápidos
    // Mín/½ pote/Pote/ALL-IN faz sempre parte da geometria, em qualquer ecrã.
    public final Rect infoRow, quickRow, sliderZone, actionRow;
    public final float raisePillCy;

    private TableLayout(float w, float h, boolean side, Rect table, Rect boardZone,
                        float boardCx, float boardCy, float bcw, float bch,
                        float potCy, float streetCy, float eventCy, Seat[] seats,
                        Rect heroPanel, Rect heroPlate, float hcx, float hcy, float hcw, float hch,
                        float cLeft, float cWidth, float cTop, float cBottom,
                        Rect infoRow, Rect quickRow, float raisePillCy,
                        Rect sliderZone, Rect actionRow) {
        widthDp = w; heightDp = h; sidePanel = side;
        this.table = table; this.boardZone = boardZone;
        this.boardCx = boardCx; this.boardCy = boardCy; boardCardW = bcw; boardCardH = bch;
        this.potCy = potCy; this.streetCy = streetCy; this.eventCy = eventCy;
        this.seats = seats; this.heroPanel = heroPanel; this.heroPlate = heroPlate;
        heroCardCx = hcx; heroCardCy = hcy; heroCardW = hcw; heroCardH = hch;
        controlsLeft = cLeft; controlsWidth = cWidth; controlsTop = cTop; controlsBottom = cBottom;
        this.infoRow = infoRow; this.quickRow = quickRow; this.raisePillCy = raisePillCy;
        this.sliderZone = sliderZone; this.actionRow = actionRow;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /**
     * Âncoras dos avatares na borda do oval: {fração x da mesa, fração y da mesa},
     * na ordem dos jogadores à volta da mesa a partir da esquerda do herói.
     */
    private static float[][] anchors(int bots) {
        switch (bots) {
            case 1: return new float[][]{{0.50f, 0.10f}};
            case 2: return new float[][]{{0.26f, 0.13f}, {0.74f, 0.13f}};
            case 3: return new float[][]{{0.14f, 0.30f}, {0.50f, 0.09f}, {0.86f, 0.30f}};
            case 4: return new float[][]{{0.13f, 0.38f}, {0.30f, 0.11f}, {0.70f, 0.11f}, {0.87f, 0.38f}};
            default: return new float[][]{
                    {0.13f, 0.40f}, {0.16f, 0.15f}, {0.50f, 0.09f}, {0.84f, 0.15f}, {0.87f, 0.40f}};
        }
    }

    public static TableLayout compute(float w, float h, int bots) {
        boolean side = w > h && (h < 620 || w > 900);
        float tableLeft, tableTop, tableRight, tableBottom;
        float heroCx, heroCy, heroW, heroH;
        float cLeft, cWidth, cBottom = h - 12;

        if (side) {
            float panelW = clamp(w * 0.32f, 282, 380);
            float panelLeft = w - panelW;
            tableLeft = 6; tableTop = 58; tableRight = panelLeft - 6; tableBottom = h - 8;
            heroW = clamp(panelW * 0.21f, 54, 68); heroH = heroW * 1.4f;
            heroCx = panelLeft + panelW / 2f;
            heroCy = 54 + heroH / 2f;
            cLeft = panelLeft + 12; cWidth = panelW - 24;
        } else {
            float tw = Math.min(w - 12, 780);
            tableLeft = (w - tw) / 2f; tableRight = tableLeft + tw;
            tableTop = h < 700 ? 50 : 64;
            heroW = clamp(w * 0.185f, 56, 82); heroH = heroW * 1.4f;
            // reserva garante ~190dp de controlos (inclui botões rápidos/ALL-IN)
            float reserve = 245 + heroH / 2f;
            tableBottom = Math.min(h - reserve, tableTop + 860);
            heroCx = w / 2f;
            heroCy = tableBottom - 6;              // sentado na borda inferior do oval
            cLeft = 14; cWidth = w - 28;
        }

        Rect table = new Rect(tableLeft, tableTop, tableRight, tableBottom);
        float tableW = table.width(), tableH = table.height();

        // Escala dos lugares conforme a mesa.
        float u = clamp(Math.min(tableW / 400f, tableH / 520f), 0.82f, 1.30f);
        float avatarR = 22f * u;
        float miniH = 40f * u, miniW = miniH / 1.4f;
        float plateW = Math.max(86f, 98f * u), plateH = Math.max(34.5f, 38f * u);
        float boxW = Math.max(plateW, miniW * 1.75f);
        float boxTopOff = miniH - 8f * u;                 // cartas a espreitar atrás do avatar
        float boxBotOff = avatarR - 5f * u + plateH;      // placa por baixo do avatar

        float[][] anch = anchors(bots);
        Seat[] seats = new Seat[bots];
        float seatsBottom = tableTop;
        for (int i = 0; i < bots; i++) {
            Seat s = new Seat();
            float ax = clamp(tableLeft + anch[i][0] * tableW, boxW / 2f + 2, w - boxW / 2f - 2);
            float ay = clamp(tableTop + anch[i][1] * tableH, boxTopOff + 2, h - boxBotOff - 2);
            s.avatarX = ax; s.avatarY = ay; s.avatarR = avatarR;
            float cardsCy = ay + 6f * u - miniH / 2f;
            s.cards = new Rect(ax - miniW * 0.88f, cardsCy - miniH / 2f,
                    ax + miniW * 0.88f, cardsCy + miniH / 2f);
            float plateTop = ay + avatarR - 5f * u;
            s.plate = new Rect(ax - plateW / 2f, plateTop, ax + plateW / 2f, plateTop + plateH);
            s.plateLine1Y = plateTop + plateH * 0.42f;
            s.plateLine2Y = plateTop + plateH * 0.82f;
            s.box = new Rect(ax - boxW / 2f, ay - boxTopOff, ax + boxW / 2f, ay + boxBotOff);
            s.dealerX = ax + avatarR * 0.92f;
            s.dealerY = ay - avatarR * 0.72f;
            seats[i] = s;
            seatsBottom = Math.max(seatsBottom, s.box.bottom);
        }

        // Centro livre: pote + street acima das comunitárias, evento por baixo.
        float bcw = clamp((tableW - 130) / 5f, 36, 60);
        float bch = bcw * 1.4f;
        float boardCx = table.centerX();
        float boardCy = tableTop + tableH * (side ? 0.64f : 0.62f);
        // Em ecrãs estreitos/baixos, desce o board para não tocar nos lugares laterais.
        float lowestSide = tableTop;
        for (int i = 0; i < bots; i++)
            if (anch[i][0] < 0.15f || anch[i][0] > 0.85f)
                lowestSide = Math.max(lowestSide, seats[i].box.bottom);
        boardCy = Math.max(boardCy, lowestSide + bch / 2f + 6);
        float maxBoardCy = side ? tableBottom - bch / 2f - 30
                : heroCy - heroH / 2f - bch / 2f - 27;
        boardCy = Math.min(boardCy, Math.max(tableTop + bch / 2f + 70, maxBoardCy));
        float potCy = boardCy - bch / 2f - 36;
        float streetCy = potCy + 20;
        float eventCy = boardCy + bch / 2f + 20;
        Rect boardZone = new Rect(boardCx - (bcw * 5 + 28) / 2f - 4, boardCy - bch / 2f - 4,
                boardCx + (bcw * 5 + 28) / 2f + 4, boardCy + bch / 2f + 4);

        // Fichas de aposta sobre o feltro, à frente de cada lugar, fora do centro.
        for (int i = 0; i < bots; i++) {
            Seat s = seats[i];
            float inward = s.avatarX < boardCx ? 1f : -1f;
            boolean lateral = anch[i][0] < 0.15f || anch[i][0] > 0.85f;
            float betX, betY;
            if (lateral) {
                betX = s.avatarX + inward * (boxW / 2f + 34);
                betY = s.avatarY + 26f * u;
            } else if (Math.abs(anch[i][0] - 0.5f) < 0.1f) {
                betX = s.avatarX;
                betY = s.plate.bottom + 18;
            } else {
                // lugares de cima: ficha por baixo da placa, deslocada para o centro
                betX = s.avatarX + inward * (boxW / 2f + 24);
                betY = s.plate.bottom + 18;
            }
            s.betX = clamp(betX, 30, w - 30);
            s.betY = clamp(betY, 14, h - 14);
            // Se ainda tocar no board, sobe a ficha até ficar livre.
            int guard = 0;
            while (s.betRect().overlaps(boardZone) && guard++ < 8) s.betY -= 14;
        }

        // Herói: cartas grandes + placa compacta por baixo (sem caixa).
        float heroPlateW = clamp(heroW * 2.6f, 176, 232);
        float heroPlateTop = heroCy + heroH / 2f + (side ? 6 : 5);
        Rect heroPlate = new Rect(heroCx - heroPlateW / 2f, heroPlateTop,
                heroCx + heroPlateW / 2f, heroPlateTop + (side ? 42 : 38));
        Rect heroPanel = new Rect(heroCx - heroW, heroCy - heroH / 2f,
                heroCx + heroW, heroPlate.bottom);
        float cTop = heroPlate.bottom + (side ? 10 : 6);

        // Pilha de controlos: info/sugestão, botões rápidos (com ALL-IN),
        // placa do valor, slider e botões de ação — sempre completa.
        // Em ecrãs baixos as alturas encolhem, mas nada desaparece.
        float avail = cBottom - cTop;
        float infoH, quickH, sliderH, actionH, gap1, pillOff, sliderOff, gap3;
        if (avail >= 196) {          // normal
            infoH = 32; quickH = 36; sliderH = 24; actionH = 54;
            gap1 = 6; pillOff = 21; sliderOff = 15; gap3 = 8;
        } else if (avail >= 179) {   // compacto (landscape telemóvel)
            infoH = 30; quickH = 34; sliderH = 22; actionH = 50;
            gap1 = 5; pillOff = 18; sliderOff = 14; gap3 = 6;
        } else {                     // muito baixo: encolhe mais, mantém tudo
            infoH = 28; quickH = 32; sliderH = 20; actionH = 46;
            gap1 = 4; pillOff = 16; sliderOff = 13; gap3 = 5;
        }
        float stackH = infoH + gap1 + quickH + pillOff + sliderOff + sliderH + gap3 + actionH;
        float y = Math.max(cTop, cBottom - stackH);
        Rect infoRow = new Rect(cLeft, y, cLeft + cWidth, y + infoH);
        y += infoH + gap1;
        Rect quickRow = new Rect(cLeft, y, cLeft + cWidth, y + quickH);
        float raisePillCy = quickRow.bottom + pillOff;
        y = raisePillCy + sliderOff;
        Rect sliderZone = new Rect(cLeft, y, cLeft + cWidth, y + sliderH);
        y += sliderH + gap3;
        Rect actionRow = new Rect(cLeft, y, cLeft + cWidth, y + actionH);

        return new TableLayout(w, h, side, table, boardZone, boardCx, boardCy, bcw, bch,
                potCy, streetCy, eventCy, seats, heroPanel, heroPlate,
                heroCx, heroCy, heroW, heroH, cLeft, cWidth, cTop, cBottom,
                infoRow, quickRow, raisePillCy, sliderZone, actionRow);
    }
}
