package pt.marcio.pokerdacasa;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Poker da Casa — Texas Hold'em No Limit contra bots, fichas virtuais.
 * UI em Canvas no mesmo estilo elegante das apps Um!.
 */
public class MainActivity extends Activity {

    private static final int NAVY = 0xFF0B1D3A;
    private static final int FELT = 0xFF0E5B3E;
    private static final int FELT_DARK = 0xFF083D29;
    private static final int GOLD = 0xFFFFC94D;
    private static final int CREAM = 0xFFFFF6E0;
    private static final int INK = 0xFF14213D;
    private static final int RED = 0xFFD62839;
    private static final int BLUE = 0xFF1E6EC8;
    private static final int GREEN = 0xFF1E9E5A;
    private static final int MUTED = 0xFF9FB0CC;

    private static final String[] BOT_NAMES = {"Inês", "Tiago", "Rita", "Miguel", "Sofia"};
    private static final double[][] BOT_PROFILES = {
            {0.35, 0.65}, {0.65, 0.45}, {0.80, 0.75}, {0.45, 0.30}, {0.60, 0.85}};
    private static final int[] AVATAR_COLORS = {0xFFD62839, 0xFF1E6EC8, 0xFFF5B000, 0xFF7B4FA6, 0xFF0E9E8A};
    private static final int[] STACK_OPTIONS = {500, 1000, 2500};
    private static final String[] DIFF_NAMES = {"Fácil", "Normal", "Difícil"};

    private enum Screen { MENU, GAME }
    private enum Overlay { NONE, RULES, STATS, PAUSE, SUGGESTION }

    private SharedPreferences prefs;
    private ToneGenerator tone;
    private GameView view;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random rng = new Random();

    private Screen screen = Screen.MENU;
    private Overlay overlay = Overlay.NONE;
    private int numBots = 3;
    private int difficulty = BotBrain.NORMAL;
    private int stackIdx = 1;
    private boolean soundOn = true;

    private PokerEngine engine;
    private int raiseTo = 0;
    private boolean raiseInit = false;
    private int countedHand = -1;
    private long handStartAt = 0;
    private long boardSeenAt = 0;
    private int boardSeenCount = 0;
    private BotBrain.Suggestion suggestion;
    private float rulesScroll = 0;
    private float lastTouchY = 0;
    private boolean sliderDragging = false;

    private final Runnable botStep = new Runnable() {
        @Override public void run() { doBotStep(); }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("poker_da_casa", MODE_PRIVATE);
        numBots = prefs.getInt("bots", 3);
        difficulty = prefs.getInt("difficulty", BotBrain.NORMAL);
        stackIdx = prefs.getInt("stackIdx", 1);
        soundOn = prefs.getBoolean("sound", true);
        try { tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 55); } catch (Exception ignored) { }
        view = new GameView();
        setContentView(view);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(botStep);
    }

    @Override protected void onResume() {
        super.onResume();
        if (screen == Screen.GAME && overlay == Overlay.NONE) scheduleBots();
    }

    // ---------- som ----------
    private void beep(int toneType, int ms) {
        if (!soundOn || tone == null) return;
        try { tone.startTone(toneType, ms); } catch (Exception ignored) { }
    }
    private void soundChip() { beep(ToneGenerator.TONE_PROP_BEEP, 70); }
    private void soundCheck() { beep(ToneGenerator.TONE_PROP_ACK, 80); }
    private void soundFold() { beep(ToneGenerator.TONE_PROP_NACK, 110); }
    private void soundWin() { beep(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 280); }
    private void soundDeal() { beep(ToneGenerator.TONE_PROP_BEEP2, 60); }

    private void saveSettings() {
        prefs.edit().putInt("bots", numBots).putInt("difficulty", difficulty)
                .putInt("stackIdx", stackIdx).putBoolean("sound", soundOn).apply();
    }

    // ---------- fluxo do jogo ----------
    private void newGame() {
        String[] names = new String[numBots + 1];
        boolean[] bots = new boolean[numBots + 1];
        names[0] = "Tu";
        for (int i = 0; i < numBots; i++) { names[i + 1] = BOT_NAMES[i]; bots[i + 1] = true; }
        engine = new PokerEngine(names, bots, STACK_OPTIONS[stackIdx], 5, 10, rng);
        for (int i = 0; i < numBots; i++) {
            engine.players.get(i + 1).looseness = BOT_PROFILES[i][0];
            engine.players.get(i + 1).aggression = BOT_PROFILES[i][1];
        }
        screen = Screen.GAME;
        overlay = Overlay.NONE;
        startHand();
    }

    private void startHand() {
        handler.removeCallbacks(botStep);
        engine.startHand();
        raiseInit = false;
        boardSeenCount = 0;
        boardSeenAt = System.currentTimeMillis();
        handStartAt = System.currentTimeMillis();
        soundDeal();
        view.invalidate();
        scheduleBots();
    }

    private boolean heroTurn() {
        return engine != null && !engine.handOver && engine.actor == 0 && overlay == Overlay.NONE;
    }

    private void scheduleBots() {
        if (engine == null || engine.handOver || overlay != Overlay.NONE) {
            if (engine != null && engine.handOver) onHandOver();
            view.invalidate();
            return;
        }
        if (engine.actor > 0) {
            handler.removeCallbacks(botStep);
            handler.postDelayed(botStep, 750 + rng.nextInt(550));
        } else {
            raiseInit = false;
        }
        view.invalidate();
    }

    private void doBotStep() {
        if (engine == null || engine.handOver || engine.actor <= 0 || overlay != Overlay.NONE) return;
        int idx = engine.actor;
        BotBrain.Decision d = BotBrain.decide(engine, idx, difficulty, rng);
        engine.act(d.action, d.raiseTo);
        if (d.action == PokerEngine.Action.FOLD) soundFold();
        else if (d.action == PokerEngine.Action.CHECK) soundCheck();
        else soundChip();
        scheduleBots();
    }

    private void heroAct(PokerEngine.Action action, int amount) {
        if (!heroTurn()) return;
        engine.act(action, amount);
        if (action == PokerEngine.Action.FOLD) soundFold();
        else if (action == PokerEngine.Action.CHECK) soundCheck();
        else soundChip();
        scheduleBots();
    }

    private void onHandOver() {
        if (countedHand == engine.handNumber) return;
        countedHand = engine.handNumber;
        PokerEngine.Player hero = engine.players.get(0);
        if (!hero.inHand) return;
        SharedPreferences.Editor ed = prefs.edit();
        ed.putInt("stat_hands", prefs.getInt("stat_hands", 0) + 1);
        int won = 0;
        for (PokerEngine.PotResult r : engine.results)
            if (r.winners.contains(0)) won += r.amount / r.winners.size();
        if (won > 0) {
            ed.putInt("stat_won", prefs.getInt("stat_won", 0) + 1);
            ed.putInt("stat_chips_won", prefs.getInt("stat_chips_won", 0) + won);
            if (won > prefs.getInt("stat_biggest", 0)) ed.putInt("stat_biggest", won);
            soundWin();
        }
        ed.apply();
    }

    private boolean allBotsOut() {
        for (int i = 1; i < engine.players.size(); i++)
            if (engine.players.get(i).stack > 0) return false;
        return true;
    }

    private void showSuggestion() {
        if (!heroTurn()) return;
        new Thread(new Runnable() {
            @Override public void run() {
                final BotBrain.Suggestion s = BotBrain.suggest(engine, 0, new Random());
                handler.post(new Runnable() {
                    @Override public void run() {
                        suggestion = s;
                        overlay = Overlay.SUGGESTION;
                        view.invalidate();
                    }
                });
            }
        }).start();
    }

    // ================= VIEW =================
    private final class GameView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Btn> buttons = new ArrayList<>();
        private RectF sliderRect;
        private int overlayButtonStart = 0;
        private float density = 1f;

        GameView() { super(MainActivity.this); }

        private float dp(float v) { return v * density; }

        private final class Btn {
            RectF rect; String id; String label; int style; boolean enabled = true;
            Btn(RectF r, String id, String label, int style) {
                rect = r; this.id = id; this.label = label; this.style = style;
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            density = getResources().getDisplayMetrics().density;
            buttons.clear();
            sliderRect = null;
            int w = getWidth(), h = getHeight();
            // fundo
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{NAVY, 0xFF10294D, FELT_DARK}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            if (screen == Screen.MENU) drawMenu(canvas, w, h);
            else drawGame(canvas, w, h);
            overlayButtonStart = buttons.size();
            if (overlay == Overlay.RULES) drawRules(canvas, w, h);
            else if (overlay == Overlay.STATS) drawStats(canvas, w, h);
            else if (overlay == Overlay.PAUSE) drawPause(canvas, w, h);
            else if (overlay == Overlay.SUGGESTION) drawSuggestion(canvas, w, h);
            if (screen == Screen.GAME) postInvalidateDelayed(70);
        }

        // ---------- primitivas ----------
        private void text(Canvas c, String s, float x, float y, float sizeSp, int color,
                          Paint.Align align, boolean bold) {
            paint.setColor(color);
            paint.setTextSize(dp(sizeSp));
            paint.setTextAlign(align);
            paint.setFakeBoldText(bold);
            paint.setStyle(Paint.Style.FILL);
            c.drawText(s, x, y, paint);
            paint.setFakeBoldText(false);
        }

        private float textWidth(String s, float sizeSp, boolean bold) {
            paint.setTextSize(dp(sizeSp));
            paint.setFakeBoldText(bold);
            float w = paint.measureText(s);
            paint.setFakeBoldText(false);
            return w;
        }

        private void roundRect(Canvas c, RectF r, float radius, int fill, int stroke) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            c.drawRoundRect(r, radius, radius, paint);
            if (stroke != 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.4f));
                paint.setColor(stroke);
                c.drawRoundRect(r, radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void pill(Canvas c, String label, float cx, float cy, int fill, int txtColor) {
            float tw = textWidth(label, 12.5f, true);
            RectF r = new RectF(cx - tw / 2 - dp(9), cy - dp(11), cx + tw / 2 + dp(9), cy + dp(11));
            roundRect(c, r, dp(11), fill, 0);
            text(c, label, cx, cy + dp(4.5f), 12.5f, txtColor, Paint.Align.CENTER, true);
        }

        private RectF R(TableLayout.Rect r) {
            return new RectF(dp(r.left), dp(r.top), dp(r.right), dp(r.bottom));
        }

        private String fitText(String s, float sizeSp, boolean bold, float maxWdp) {
            if (textWidth(s, sizeSp, bold) <= dp(maxWdp)) return s;
            String t = s;
            while (t.length() > 1 && textWidth(t + "…", sizeSp, bold) > dp(maxWdp))
                t = t.substring(0, t.length() - 1);
            return t + "…";
        }

        private void button(Canvas c, RectF r, String id, String label, int style, boolean enabled) {
            int fill, txt = Color.WHITE;
            switch (style) {
                case 1: fill = GOLD; txt = INK; break;          // principal
                case 2: fill = RED; break;                       // desistir
                case 3: fill = BLUE; break;                      // igualar
                case 4: fill = GREEN; break;                     // subir
                case 5: fill = 0xFF22365C; break;                // secundário
                default: fill = 0xFF22365C;
            }
            if (!enabled) { fill = 0xFF3A4763; txt = MUTED; }
            roundRect(c, r, dp(14), fill, style == 5 ? 0xFF3D5A8C : 0);
            text(c, label, r.centerX(), r.centerY() + dp(5.5f), 15f, txt, Paint.Align.CENTER, true);
            Btn b = new Btn(r, id, label, style);
            b.enabled = enabled;
            buttons.add(b);
        }

        private void chip(Canvas c, float cx, float cy, float r, int color, String label) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            c.drawCircle(cx, cy, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2.4f));
            paint.setColor(Color.WHITE);
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4;
                c.drawLine(cx + (float) Math.cos(a) * r * 0.76f, cy + (float) Math.sin(a) * r * 0.76f,
                        cx + (float) Math.cos(a) * r * 0.97f, cy + (float) Math.sin(a) * r * 0.97f, paint);
            }
            paint.setStrokeWidth(dp(1.2f));
            c.drawCircle(cx, cy, r * 0.58f, paint);
            paint.setStyle(Paint.Style.FILL);
            if (label != null) text(c, label, cx, cy + dp(4), 11f, Color.WHITE, Paint.Align.CENTER, true);
        }

        /** Carta virada para cima, aspeto profissional: índices nos dois cantos,
         *  pips desenhados, figuras com moldura. scaleX 0..1 anima o virar. */
        private void drawCardFace(Canvas c, Card card, float cx, float cy, float w, float h,
                                  float scaleX, boolean highlight, boolean dim) {
            float cw = w * Math.max(0.06f, Math.abs(scaleX));
            RectF r = new RectF(cx - cw / 2, cy - h / 2, cx + cw / 2, cy + h / 2);
            float radius = Math.min(dp(10), w * 0.12f);
            // sombra
            paint.setColor(0x55000000);
            c.drawRoundRect(new RectF(r.left + dp(2), r.top + dp(3), r.right + dp(2), r.bottom + dp(3)),
                    radius, radius, paint);
            if (highlight) {
                paint.setColor(0x77FFC94D);
                c.drawRoundRect(new RectF(r.left - dp(4), r.top - dp(4), r.right + dp(4), r.bottom + dp(4)),
                        radius + dp(4), radius + dp(4), paint);
            }
            roundRect(c, r, radius, 0xFFFFFCF4, highlight ? GOLD : 0xFFC9BFA8);
            if (scaleX < 0.45f) return;
            int col = card.red() ? RED : INK;
            float wdp = w / density, hdp = h / density;
            boolean small = wdp < 36;
            // Centro primeiro, índices por cima no fim: os pips vivem na área
            // central (CardArt) e nunca tapam os números dos cantos.
            if (card.rank == 14) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.4f));
                paint.setColor(GOLD);
                c.drawCircle(cx, cy, w * CardArt.ACE_RING_R, paint);
                paint.setStyle(Paint.Style.FILL);
                text(c, card.suitSymbol(), cx, r.top + h * CardArt.ACE_BASELINE,
                        CardArt.aceSuitSize(hdp), col, Paint.Align.CENTER, false);
            } else if (card.rank >= 11) {
                float[] f = CardArt.faceFrame();
                RectF frame = new RectF(r.left + w * f[0], r.top + h * f[1],
                        r.left + w * f[2], r.top + h * f[3]);
                roundRect(c, frame, dp(6), card.red() ? 0xFFFBE9E4 : 0xFFE8EDF7, GOLD);
                text(c, card.rankLabel(), cx, cy + h * 0.10f, hdp * 0.40f, col, Paint.Align.CENTER, true);
                text(c, card.suitSymbol(), cx, cy + h * 0.30f, hdp * 0.22f, col, Paint.Align.CENTER, false);
                text(c, "♛", cx, frame.top + h * 0.17f, hdp * 0.16f, 0xFFB8860B, Paint.Align.CENTER, false);
            } else if (small) {
                text(c, card.suitSymbol(), r.left + w * CardArt.smallSuitX(card.rank),
                        r.top + h * CardArt.SMALL_BASELINE, CardArt.smallSuitSize(hdp, card.rank), col,
                        Paint.Align.CENTER, false);
            } else {
                float pip = CardArt.pipSize(hdp, card.rank);
                for (float[] pos : CardArt.pips(card.rank)) {
                    float px = r.left + w * pos[0];
                    float py = r.top + h * pos[1];
                    float baseline = py + dp(pip) * 0.32f;
                    if (pos[2] > 0) {
                        c.save();
                        c.rotate(180, px, py);
                        text(c, card.suitSymbol(), px, baseline, pip, col, Paint.Align.CENTER, false);
                        c.restore();
                    } else {
                        text(c, card.suitSymbol(), px, baseline, pip, col, Paint.Align.CENTER, false);
                    }
                }
            }
            // Índices dos cantos, sempre livres e legíveis.
            float idxSize = CardArt.indexRankSize(wdp, card.rank);
            float suitSize = CardArt.indexSuitSize(wdp, card.rank);
            float ix = r.left + w * CardArt.INDEX_X;
            text(c, card.rankLabel(), ix, r.top + h * CardArt.RANK_BASELINE, idxSize, col,
                    Paint.Align.LEFT, true);
            text(c, card.suitSymbol(), ix + w * 0.015f, r.top + h * CardArt.SUIT_BASELINE,
                    suitSize, col, Paint.Align.LEFT, false);
            if (!small) {
                c.save();
                c.rotate(180, cx, cy);
                text(c, card.rankLabel(), ix, r.top + h * CardArt.RANK_BASELINE, idxSize, col,
                        Paint.Align.LEFT, true);
                text(c, card.suitSymbol(), ix + w * 0.015f, r.top + h * CardArt.SUIT_BASELINE,
                        suitSize, col, Paint.Align.LEFT, false);
                c.restore();
            }
            if (dim) {
                paint.setColor(0x8C22365C);
                c.drawRoundRect(r, radius, radius, paint);
            }
        }

        private void drawCardBack(Canvas c, float cx, float cy, float w, float h, boolean dim) {
            RectF r = new RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
            float radius = Math.min(dp(9), w * 0.14f);
            paint.setColor(0x55000000);
            c.drawRoundRect(new RectF(r.left + dp(1.5f), r.top + dp(2.5f), r.right + dp(1.5f), r.bottom + dp(2.5f)),
                    radius, radius, paint);
            roundRect(c, r, radius, 0xFFFFFCF4, 0xFFC9BFA8);
            RectF inner = new RectF(r.left + dp(3.5f), r.top + dp(3.5f), r.right - dp(3.5f), r.bottom - dp(3.5f));
            paint.setShader(new LinearGradient(inner.left, inner.top, inner.right, inner.bottom,
                    new int[]{0xFF1B3A6B, NAVY, 0xFF081426}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(inner, radius * 0.7f, radius * 0.7f, paint);
            paint.setShader(null);
            // padrão em losango
            c.save();
            Path clip = new Path();
            clip.addRoundRect(inner, radius * 0.7f, radius * 0.7f, Path.Direction.CW);
            c.clipPath(clip);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(0.9f));
            paint.setColor(0x335A7DB8);
            float step = dp(9);
            for (float x = inner.left - inner.height(); x < inner.right; x += step) {
                c.drawLine(x, inner.bottom, x + inner.height(), inner.top, paint);
                c.drawLine(x, inner.top, x + inner.height(), inner.bottom, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            c.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.3f));
            paint.setColor(GOLD);
            c.drawCircle(cx, cy, w * 0.27f, paint);
            paint.setStyle(Paint.Style.FILL);
            text(c, "♠", cx, cy + h * 0.13f, (h / density) * 0.34f, GOLD, Paint.Align.CENTER, false);
            if (dim) {
                paint.setColor(0x8C22365C);
                c.drawRoundRect(r, radius, radius, paint);
            }
        }

        private void wrapText(Canvas c, String s, float x, float y, float maxW, float sizeSp,
                              int color, float lineH) {
            String[] words = s.split(" ");
            StringBuilder line = new StringBuilder();
            float cy = y;
            for (String word : words) {
                String trial = line.length() == 0 ? word : line + " " + word;
                if (textWidth(trial, sizeSp, false) > maxW && line.length() > 0) {
                    text(c, line.toString(), x, cy, sizeSp, color, Paint.Align.LEFT, false);
                    cy += lineH;
                    line = new StringBuilder(word);
                } else line = new StringBuilder(trial);
            }
            if (line.length() > 0) text(c, line.toString(), x, cy, sizeSp, color, Paint.Align.LEFT, false);
        }

        // ---------- menu ----------
        private void drawMenu(Canvas c, int w, int h) {
            float cx = w / 2f;
            text(c, "♠ Poker da Casa ♥", cx, dp(78), 34f, CREAM, Paint.Align.CENTER, true);
            text(c, "Texas Hold'em contra bots · fichas virtuais", cx, dp(106), 14f, MUTED, Paint.Align.CENTER, false);
            // cartas decorativas
            drawCardFace(c, new Card(14, Card.ESPADAS), cx - dp(52), dp(196), dp(84), dp(118), 1f, false, false);
            drawCardFace(c, new Card(13, Card.COPAS), cx + dp(52), dp(196), dp(84), dp(118), 1f, false, false);
            chip(c, cx - dp(96), dp(272), dp(24), RED, null);
            chip(c, cx, dp(284), dp(27), 0xFFF0B000, null);
            chip(c, cx + dp(96), dp(272), dp(24), BLUE, null);

            float y = dp(348);
            y = selector(c, w, y, "Adversários", new String[]{"1", "2", "3", "4", "5"}, numBots - 1, "bots");
            y = selector(c, w, y, "Dificuldade", DIFF_NAMES, difficulty, "diff");
            String[] stacks = new String[STACK_OPTIONS.length];
            for (int i = 0; i < stacks.length; i++) stacks[i] = String.valueOf(STACK_OPTIONS[i]);
            y = selector(c, w, y, "Fichas iniciais", stacks, stackIdx, "stack");
            y = selector(c, w, y, "Som", new String[]{"Ligado", "Desligado"}, soundOn ? 0 : 1, "sound");

            button(c, new RectF(dp(48), y + dp(6), w - dp(48), y + dp(66)), "play", "▶  Jogar", 1, true);
            float by = y + dp(82);
            button(c, new RectF(dp(48), by, cx - dp(8), by + dp(52)), "rules", "Regras", 5, true);
            button(c, new RectF(cx + dp(8), by, w - dp(48), by + dp(52)), "stats", "Estatísticas", 5, true);
            text(c, "Sem dinheiro real. Só diversão.", cx, h - dp(26), 12.5f, MUTED, Paint.Align.CENTER, false);
        }

        private float selector(Canvas c, int w, float y, String label, String[] options,
                               int selected, String id) {
            text(c, label, dp(48), y + dp(16), 14f, CREAM, Paint.Align.LEFT, true);
            float x = dp(48);
            float totalW = w - dp(96);
            float bw = (totalW - dp(8) * (options.length - 1)) / options.length;
            for (int i = 0; i < options.length; i++) {
                RectF r = new RectF(x + i * (bw + dp(8)), y + dp(26), x + i * (bw + dp(8)) + bw, y + dp(70));
                boolean sel = i == selected;
                roundRect(c, r, dp(12), sel ? GOLD : 0xFF22365C, sel ? 0 : 0xFF3D5A8C);
                text(c, options[i], r.centerX(), r.centerY() + dp(5), 14.5f,
                        sel ? INK : CREAM, Paint.Align.CENTER, true);
                buttons.add(new Btn(r, id + ":" + i, options[i], 5));
            }
            return y + dp(88);
        }

        // ---------- mesa ----------
        private TableLayout layout;

        private void drawGame(Canvas c, int w, int h) {
            float cx = w / 2f;
            layout = TableLayout.compute(w / density, h / density, engine.players.size() - 1);
            // barra superior
            button(c, new RectF(dp(12), dp(10), dp(62), dp(54)), "pause", "☰", 5, true);
            float titleCx = layout.sidePanel ? dp(layout.table.centerX()) : cx;
            text(c, "Poker da Casa", titleCx, dp(34), 17f, CREAM, Paint.Align.CENTER, true);
            text(c, DIFF_NAMES[difficulty] + " · blinds 5/10 · mão " + engine.handNumber,
                    titleCx, dp(54), 11.5f, MUTED, Paint.Align.CENTER, false);
            if (!layout.sidePanel)
                button(c, new RectF(w - dp(62), dp(10), w - dp(12), dp(54)), "soundToggle",
                        soundOn ? "🔊" : "🔇", 5, true);

            // mesa: rail de madeira + feltro com luz central
            RectF table = R(layout.table);
            paint.setShader(new LinearGradient(table.left, table.top, table.left, table.bottom,
                    new int[]{0xFF8A5A33, 0xFF6B4A2B, 0xFF4A2F1B}, null, Shader.TileMode.CLAMP));
            c.drawOval(table, paint);
            paint.setShader(null);
            RectF felt = new RectF(table.left + dp(11), table.top + dp(11),
                    table.right - dp(11), table.bottom - dp(11));
            paint.setShader(new RadialGradient(felt.centerX(), felt.centerY(),
                    Math.max(felt.width(), felt.height()) * 0.62f,
                    new int[]{0xFF17875C, FELT, FELT_DARK}, new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawOval(felt, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(0x99FFC94D);
            c.drawOval(felt, paint);
            paint.setStyle(Paint.Style.FILL);
            // marca de água central
            text(c, "♠", dp(layout.boardCx), dp(layout.boardCy) + dp(30), 74f, 0x14FFFFFF,
                    Paint.Align.CENTER, false);

            // pote e street destacados
            pill(c, "Pote: " + engine.potTotal(), dp(layout.boardCx), dp(layout.potCy),
                    0xE614213D, GOLD);
            text(c, engine.handOver ? "Fim da mão" : engine.streetName(),
                    dp(layout.boardCx), dp(layout.streetCy), 12.5f, 0xFFCFE8D8,
                    Paint.Align.CENTER, true);
            // board
            if (engine.board.size() != boardSeenCount) {
                boardSeenCount = engine.board.size();
                boardSeenAt = System.currentTimeMillis();
            }
            float cardW = dp(layout.boardCardW), cardH = dp(layout.boardCardH);
            for (int i = 0; i < 5; i++) {
                float x = dp(layout.boardCx) + (i - 2) * (cardW + dp(7));
                float y = dp(layout.boardCy);
                if (i < engine.board.size()) {
                    long age = System.currentTimeMillis() - boardSeenAt - (long) (i * 130);
                    float t = Math.max(0f, Math.min(1f, age / 260f));
                    Card card = engine.board.get(i);
                    boolean win = engine.handOver && engine.winningCardIds.contains(card.id());
                    if (t < 0.5f) drawCardBack(c, x, y, cardW * (1 - t * 1.6f), cardH, false);
                    else drawCardFace(c, card, x, y, cardW, cardH, (t - 0.5f) * 2f, win, false);
                } else {
                    RectF r = new RectF(x - cardW / 2, y - cardH / 2, x + cardW / 2, y + cardH / 2);
                    roundRect(c, r, dp(9), 0x2A000000, 0x44FFFFFF);
                }
            }
            if (!engine.events.isEmpty()) {
                String ev = engine.events.get(engine.events.size() - 1);
                text(c, fitText(ev, 12f, false, layout.boardZone.width()),
                        dp(layout.boardCx), dp(layout.eventCy), 12f, 0xFFCFE8D8,
                        Paint.Align.CENTER, false);
            }

            for (int i = 1; i < engine.players.size(); i++)
                drawOpponent(c, i, layout.seats[i - 1]);

            drawHero(c, w, h);
            if (engine.handOver) drawHandOver(c, w, h);
            else if (heroTurn()) drawActions(c, w, h);
            else {
                String who = engine.actor > 0 ? engine.players.get(engine.actor).name : "";
                float ty = dp(layout.controlsBottom) - dp(26);
                float tx = dp(layout.controlsLeft + layout.controlsWidth / 2f);
                if (!who.isEmpty())
                    text(c, "Vez de " + who + "…", tx, ty, 14f, MUTED, Paint.Align.CENTER, false);
            }
        }

        private void drawOpponent(Canvas c, int idx, TableLayout.Seat seat) {
            PokerEngine.Player p = engine.players.get(idx);
            boolean out = p.stack == 0 && !p.inHand;
            boolean turn = engine.actor == idx && !engine.handOver;
            float ax = dp(seat.avatarX), ay = dp(seat.avatarY), ar = dp(seat.avatarR);
            float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 220.0);

            // sombra do lugar sobre o feltro
            paint.setColor(0x40000000);
            c.drawOval(new RectF(ax - ar * 1.25f, ay + ar * 0.55f, ax + ar * 1.25f, ay + ar * 1.05f), paint);

            // duas cartas pequenas a espreitar atrás do avatar, ligeiramente em leque
            if (p.inHand) {
                float ch = dp(seat.cards.height()), cw = ch / 1.4f;
                float cy = dp(seat.cards.centerY());
                boolean reveal = engine.handOver && !p.folded && engine.street == 4;
                for (int k = 0; k < 2; k++) {
                    float cardX = ax + (k == 0 ? -cw * 0.34f : cw * 0.34f);
                    c.save();
                    c.rotate(k == 0 ? -9f : 9f, cardX, cy + ch / 2f);
                    if (reveal) {
                        Card card = p.hole[k];
                        boolean win = engine.winningCardIds.contains(card.id());
                        drawCardFace(c, card, cardX, cy, cw, ch, 1f, win, false);
                    } else {
                        drawCardBack(c, cardX, cy, cw, ch, p.folded);
                    }
                    c.restore();
                }
            }

            // avatar circular sentado na borda da mesa
            int avatarColor = out || p.folded ? 0xFF3A4763
                    : AVATAR_COLORS[(idx - 1) % AVATAR_COLORS.length];
            paint.setShader(new RadialGradient(ax - ar * 0.35f, ay - ar * 0.4f, ar * 1.5f,
                    new int[]{lighten(avatarColor), avatarColor}, null, Shader.TileMode.CLAMP));
            c.drawCircle(ax, ay, ar, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(turn ? 3f : 2f));
            paint.setColor(turn ? Color.argb((int) (170 + 85 * pulse), 255, 201, 77) : 0xE6FFFFFF);
            c.drawCircle(ax, ay, ar, paint);
            if (turn) {
                paint.setStrokeWidth(dp(2f));
                paint.setColor(Color.argb((int) (60 + 70 * pulse), 255, 201, 77));
                c.drawCircle(ax, ay, ar + dp(4.5f), paint);
            }
            paint.setStyle(Paint.Style.FILL);
            text(c, p.name.substring(0, 1), ax, ay + ar * 0.36f, seat.avatarR * 0.72f,
                    Color.WHITE, Paint.Align.CENTER, true);
            if (engine.dealer == idx)
                chip(c, dp(seat.dealerX), dp(seat.dealerY), dp(10f), 0xFFF2F2F2, "D");

            // placa compacta por baixo do avatar: nome + fichas, ação discreta
            RectF plate = R(seat.plate);
            roundRect(c, plate, plate.height() / 2f,
                    out || p.folded ? 0xCC1A2740 : 0xE614213D, turn ? GOLD : 0xFF3D5A8C);
            String line1 = p.name + " · " + p.stack;
            text(c, fitText(line1, 12f, true, seat.plate.width() - 14), plate.centerX(),
                    dp(seat.plateLine1Y), 12f, p.folded || out ? MUTED : CREAM,
                    Paint.Align.CENTER, true);
            String status;
            int statusColor = 0xFFCFE8D8;
            if (out) { status = "eliminado"; statusColor = MUTED; }
            else if (p.allIn && p.active()) { status = "ALL-IN"; statusColor = 0xFFFF8A94; }
            else if (engine.handOver && !p.folded && engine.showdownNames[idx] != null) {
                status = engine.showdownNames[idx]; statusColor = GOLD;
            } else status = p.lastAction;
            if (status != null && !status.isEmpty())
                text(c, fitText(status, 10.5f, true, seat.plate.width() - 12), plate.centerX(),
                        dp(seat.plateLine2Y), 10.5f, statusColor, Paint.Align.CENTER, true);

            // ficha de aposta sobre o feltro, à frente do lugar
            if (p.bet > 0 && p.inHand) {
                RectF br = R(seat.betRect());
                roundRect(c, br, br.height() / 2f, 0xE614213D, 0xFF3D5A8C);
                chip(c, br.left + dp(13), br.centerY(), dp(9f), RED, null);
                text(c, String.valueOf(p.bet), br.centerX() + dp(8), br.centerY() + dp(4.5f),
                        12.5f, GOLD, Paint.Align.CENTER, true);
            }
        }

        private int lighten(int color) {
            int r = Math.min(255, Color.red(color) + 55);
            int g = Math.min(255, Color.green(color) + 55);
            int b = Math.min(255, Color.blue(color) + 55);
            return Color.rgb(r, g, b);
        }

        private void drawHero(Canvas c, int w, int h) {
            PokerEngine.Player hero = engine.players.get(0);
            float cx = dp(layout.heroCardCx), cy = dp(layout.heroCardCy);
            float cw = dp(layout.heroCardW), ch = dp(layout.heroCardH);
            // brilho subtil atrás das cartas quando é a vez do herói (sem caixa)
            if (heroTurn()) {
                float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 220.0);
                paint.setShader(new RadialGradient(cx, cy, cw * 1.9f,
                        new int[]{Color.argb((int) (52 + 40 * pulse), 255, 201, 77), 0x00FFC94D},
                        null, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, cw * 1.9f, paint);
                paint.setShader(null);
            }
            long age = System.currentTimeMillis() - handStartAt;
            float t = Math.max(0f, Math.min(1f, age / 420f));
            float slide = (1 - t) * dp(46);
            if (hero.inHand) {
                for (int k = 0; k < 2; k++) {
                    Card card = hero.hole[k];
                    boolean win = engine.handOver && engine.winningCardIds.contains(card.id());
                    float x = cx + (k == 0 ? -cw * 0.56f : cw * 0.56f);
                    c.save();
                    c.rotate(k == 0 ? -3f : 3f, x, cy + ch / 2f);
                    drawCardFace(c, card, x, cy + slide, cw, ch,
                            Math.min(1f, t * 1.6f), win, hero.folded);
                    c.restore();
                }
            }
            if (engine.dealer == 0)
                chip(c, cx - cw * 1.28f, cy + ch * 0.28f, dp(12), 0xFFF2F2F2, "D");
            // placa compacta: fichas/aposta e mão atual, sem caixa grande
            RectF plate = R(layout.heroPlate);
            roundRect(c, plate, plate.height() / 2f, 0xE614213D, heroTurn() ? GOLD : 0xFF3D5A8C);
            String label = "Tu · 🪙 " + hero.stack + (hero.bet > 0 ? " · aposta " + hero.bet : "");
            text(c, fitText(label, 13.5f, true, layout.heroPlate.width() - 18), plate.centerX(),
                    plate.top + dp(18), 13.5f, CREAM, Paint.Align.CENTER, true);
            String sub;
            int subColor = GOLD;
            if (hero.allIn && hero.active()) { sub = "ALL-IN"; subColor = 0xFFFF8A94; }
            else if (hero.folded) { sub = "Desististe"; subColor = MUTED; }
            else if (hero.inHand && engine.board.size() >= 3) {
                Card[] cards = new Card[2 + engine.board.size()];
                cards[0] = hero.hole[0]; cards[1] = hero.hole[1];
                for (int i = 0; i < engine.board.size(); i++) cards[2 + i] = engine.board.get(i);
                sub = HandEval.evaluate(cards).name();
            } else if (engine.handOver && engine.showdownNames[0] != null) {
                sub = engine.showdownNames[0];
            } else sub = "";
            if (!sub.isEmpty())
                text(c, fitText(sub, 11.5f, true, layout.heroPlate.width() - 18), plate.centerX(),
                        plate.top + dp(35), 11.5f, subColor, Paint.Align.CENTER, true);
        }

        private void drawActions(Canvas c, int w, int h) {
            int toCall = engine.toCall(0);
            int pot = engine.potTotal();
            boolean canRaise = engine.canRaise(0);
            float x0 = dp(layout.controlsLeft);
            float cwTotal = dp(layout.controlsWidth);
            int min = canRaise ? engine.minRaiseTo(0) : 0;
            int max = canRaise ? engine.maxRaiseTo(0) : 0;
            if (canRaise) {
                if (!raiseInit) {
                    raiseTo = Math.min(max, Math.max(min,
                            engine.currentBet + Math.max(engine.minRaise, pot / 2)));
                    raiseInit = true;
                }
                raiseTo = Math.max(min, Math.min(max, raiseTo));
            }
            // botões de ação (geometria do TableLayout: sempre dentro do ecrã)
            float by = dp(layout.actionRow.top);
            float btnH = dp(layout.actionRow.height());
            float bw3 = (cwTotal - dp(16)) / 3f;
            button(c, new RectF(x0, by, x0 + bw3, by + btnH), "fold", "Desistir", 2, true);
            String callLabel = toCall == 0 ? "Passar"
                    : toCall >= engine.players.get(0).stack
                    ? "All-in " + engine.players.get(0).stack : "Igualar " + toCall;
            button(c, new RectF(x0 + bw3 + dp(8), by, x0 + bw3 * 2 + dp(8), by + btnH),
                    "call", callLabel, 3, true);
            String raiseLabel = canRaise
                    ? (raiseTo >= max ? "ALL-IN!" : "Subir " + raiseTo) : "Subir";
            button(c, new RectF(x0 + bw3 * 2 + dp(16), by, x0 + cwTotal, by + btnH),
                    "raise", raiseLabel, 4, canRaise);

            // linha pote / sugestão
            float infoTop = dp(layout.infoRow.top);
            float infoH = dp(layout.infoRow.height());
            float sugW = Math.min(dp(118), cwTotal * 0.38f);
            button(c, new RectF(x0 + cwTotal - sugW, infoTop, x0 + cwTotal, infoTop + infoH),
                    "suggest", "💡 Sugestão", 5, true);
            text(c, toCall > 0 ? "Para igualar: " + toCall + " · Pote: " + pot : "Pote: " + pot,
                    x0 + dp(2), infoTop + infoH / 2f + dp(5), 13.5f, CREAM,
                    Paint.Align.LEFT, true);
            if (!canRaise) return;

            // botões rápidos SEMPRE visíveis, com ALL-IN em destaque (v1.3)
            String[] quick = {"Mín", "½ pote", "Pote", "ALL-IN"};
            float qTop = dp(layout.quickRow.top);
            float qH = dp(layout.quickRow.height());
            float bw = (cwTotal - dp(24)) / 4f;
            for (int i = 0; i < 4; i++) {
                RectF r = new RectF(x0 + i * (bw + dp(8)), qTop,
                        x0 + i * (bw + dp(8)) + bw, qTop + qH);
                boolean allInBtn = i == 3;
                boolean selected = (i == 0 && raiseTo <= min)
                        || (allInBtn && raiseTo >= max);
                roundRect(c, r, dp(11),
                        allInBtn ? 0xFF7A1F2B : 0xFF22365C,
                        selected ? GOLD : (allInBtn ? 0xFFFF8A94 : 0xFF3D5A8C));
                text(c, quick[i], r.centerX(), r.centerY() + dp(5), 13.5f,
                        allInBtn ? 0xFFFFE3E6 : CREAM, Paint.Align.CENTER, true);
                buttons.add(new Btn(r, "quick:" + i, quick[i], 5));
            }
            // valor acima do slider (mín/máx dentro da placa, nunca sobre botões)
            pill(c, raiseTo >= max ? "ALL-IN · " + max
                            : "Subir para " + raiseTo + "  ·  mín " + min + " · máx " + max,
                    x0 + cwTotal / 2f, dp(layout.raisePillCy), GOLD, INK);
            sliderRect = new RectF(x0 + dp(16), dp(layout.sliderZone.top),
                    x0 + cwTotal - dp(16), dp(layout.sliderZone.bottom));
            drawSlider(c, min, max);
        }

        private void drawSlider(Canvas c, int min, int max) {
            float frac = max > min ? (raiseTo - min) / (float) (max - min) : 1f;
            paint.setColor(0xFF22365C);
            c.drawRoundRect(new RectF(sliderRect.left, sliderRect.centerY() - dp(5),
                    sliderRect.right, sliderRect.centerY() + dp(5)), dp(5), dp(5), paint);
            paint.setColor(GOLD);
            c.drawRoundRect(new RectF(sliderRect.left, sliderRect.centerY() - dp(5),
                    sliderRect.left + sliderRect.width() * frac, sliderRect.centerY() + dp(5)),
                    dp(5), dp(5), paint);
            float knobX = sliderRect.left + sliderRect.width() * frac;
            paint.setColor(CREAM);
            c.drawCircle(knobX, sliderRect.centerY(), dp(13), paint);
            paint.setColor(INK);
            c.drawCircle(knobX, sliderRect.centerY(), dp(5.5f), paint);
        }

        private void drawHandOver(Canvas c, int w, int h) {
            float x0 = dp(layout.controlsLeft);
            float cwTotal = dp(layout.controlsWidth);
            float cx = x0 + cwTotal / 2f;
            StringBuilder sb = new StringBuilder();
            for (PokerEngine.PotResult r : engine.results) {
                if (sb.length() > 0) sb.append("\n");
                for (int i = 0; i < r.winners.size(); i++) {
                    if (i > 0) sb.append(" e ");
                    int wi = r.winners.get(i);
                    sb.append(wi == 0 ? "Ganhaste" : engine.players.get(wi).name + " ganhou");
                }
                sb.append(" ").append(r.amount);
                if (!r.handName.isEmpty()) sb.append(" com ").append(r.handName);
            }
            if (allBotsOut()) sb.append("\n🏆 Venceste a mesa!");
            String[] lines = sb.toString().split("\n");
            float btnH = dp(56);
            float by = dp(layout.controlsBottom) - btnH;
            float boxH = dp(30) + lines.length * dp(24);
            float boxY = Math.max(dp(layout.heroPanel.bottom) + dp(8), by - dp(12) - boxH);
            roundRect(c, new RectF(x0, boxY, x0 + cwTotal, boxY + boxH), dp(16), 0xE614213D, GOLD);
            for (int i = 0; i < lines.length; i++)
                text(c, fitText(lines[i], 15f, true, layout.controlsWidth - 24), cx,
                        boxY + dp(32) + i * dp(24), 15f,
                        lines[i].startsWith("Ganhaste") || lines[i].contains("🏆") ? GOLD : CREAM,
                        Paint.Align.CENTER, true);
            PokerEngine.Player hero = engine.players.get(0);
            String mainId, mainLabel;
            if (allBotsOut()) { mainId = "newGame"; mainLabel = "Nova mesa"; }
            else if (hero.stack == 0) { mainId = "rebuy"; mainLabel = "Recarregar " + STACK_OPTIONS[stackIdx]; }
            else { mainId = "nextHand"; mainLabel = "Próxima mão ▶"; }
            button(c, new RectF(x0, by, cx - dp(8), by + btnH), mainId, mainLabel, 1, true);
            button(c, new RectF(cx + dp(8), by, x0 + cwTotal, by + btnH), "menu", "Menu", 5, true);
        }

        // ---------- overlays ----------
        private void dim(Canvas c, int w, int h) {
            paint.setColor(0xB30A1428);
            c.drawRect(0, 0, w, h, paint);
        }

        private RectF panel(Canvas c, int w, int h, float topDp, float bottomDp) {
            RectF r = new RectF(dp(22), dp(topDp), w - dp(22), h - dp(bottomDp));
            roundRect(c, r, dp(20), 0xFF12264A, 0xFF3D5A8C);
            return r;
        }

        private void drawRules(Canvas c, int w, int h) {
            dim(c, w, h);
            RectF r = panel(c, w, h, 56, 96);
            text(c, "Regras — Texas Hold'em", w / 2f, r.top + dp(38), 19f, CREAM, Paint.Align.CENTER, true);
            String[] lines = {
                    "• Cada jogador recebe 2 cartas. Saem 5 cartas comuns: flop (3), turn (1) e river (1).",
                    "• Ganha a melhor mão de 5 cartas entre as tuas 2 e as 5 da mesa.",
                    "• Blinds 5/10: os dois jogadores à esquerda do dealer (D) apostam antes das cartas. O dealer roda em cada mão.",
                    "• Em cada ronda podes desistir, passar (sem aposta), igualar ou subir. Subida mínima: o tamanho da última subida.",
                    "• All-in: apostas todas as fichas. Criam-se potes laterais (side pots) para quem apostou mais.",
                    "• No showdown, quem não desistiu mostra as cartas. Empates dividem o pote.",
                    "• Bots eliminados saem da mesa. Se ficares sem fichas, podes recarregar.",
                    "• Fichas virtuais, sem dinheiro real.",
                    "",
                    "Mãos, da mais forte para a mais fraca:",
                    "1. Royal flush — A K Q J 10 do mesmo naipe",
                    "2. Sequência de cor — 5 seguidas do mesmo naipe",
                    "3. Quadra — 4 cartas iguais",
                    "4. Full house — trio + par",
                    "5. Cor — 5 do mesmo naipe",
                    "6. Sequência — 5 seguidas (A-2-3-4-5 conta)",
                    "7. Trio — 3 cartas iguais",
                    "8. Dois pares",
                    "9. Par",
                    "10. Carta alta",
                    "",
                    "Dica: usa o botão Sugestão na tua vez — mostra a equity estimada da tua mão.",
            };
            c.save();
            c.clipRect(new RectF(r.left + dp(8), r.top + dp(52), r.right - dp(8), r.bottom - dp(14)));
            float y = r.top + dp(78) - rulesScroll;
            for (String line : lines) {
                if (line.isEmpty()) { y += dp(14); continue; }
                // quebra manual simples por largura
                String rest = line;
                while (textWidth(rest, 13.5f, false) > r.width() - dp(40)) {
                    int cut = rest.lastIndexOf(' ', Math.min(rest.length() - 1, 52));
                    if (cut <= 0) break;
                    text(c, rest.substring(0, cut), r.left + dp(20), y, 13.5f, 0xFFD8E4F8, Paint.Align.LEFT, false);
                    y += dp(20);
                    rest = "   " + rest.substring(cut + 1);
                }
                text(c, rest, r.left + dp(20), y, 13.5f, 0xFFD8E4F8, Paint.Align.LEFT, false);
                y += dp(23);
            }
            c.restore();
            button(c, new RectF(dp(48), h - dp(84), w - dp(48), h - dp(30)), "closeOverlay", "Fechar", 1, true);
        }

        private void drawStats(Canvas c, int w, int h) {
            dim(c, w, h);
            RectF r = panel(c, w, h, 120, 180);
            text(c, "Estatísticas", w / 2f, r.top + dp(42), 20f, CREAM, Paint.Align.CENTER, true);
            int hands = prefs.getInt("stat_hands", 0);
            int won = prefs.getInt("stat_won", 0);
            String[][] rows = {
                    {"Mãos jogadas", String.valueOf(hands)},
                    {"Mãos ganhas", won + (hands > 0 ? " (" + Math.round(won * 100f / hands) + "%)" : "")},
                    {"Maior pote ganho", String.valueOf(prefs.getInt("stat_biggest", 0))},
                    {"Fichas ganhas (total)", String.valueOf(prefs.getInt("stat_chips_won", 0))},
                    {"Recargas", String.valueOf(prefs.getInt("stat_rebuys", 0))},
            };
            float y = r.top + dp(92);
            for (String[] row : rows) {
                text(c, row[0], r.left + dp(26), y, 15f, MUTED, Paint.Align.LEFT, false);
                text(c, row[1], r.right - dp(26), y, 15f, CREAM, Paint.Align.RIGHT, true);
                y += dp(38);
            }
            button(c, new RectF(dp(48), r.bottom - dp(124), w - dp(48), r.bottom - dp(72)),
                    "resetStats", "Apagar estatísticas", 5, true);
            button(c, new RectF(dp(48), h - dp(84), w - dp(48), h - dp(30)), "closeOverlay", "Fechar", 1, true);
        }

        private void drawPause(Canvas c, int w, int h) {
            dim(c, w, h);
            RectF r = panel(c, w, h, 150, 150);
            text(c, "Pausa", w / 2f, r.top + dp(46), 22f, CREAM, Paint.Align.CENTER, true);
            float y = r.top + dp(78);
            button(c, new RectF(dp(52), y, w - dp(52), y + dp(56)), "resume", "Continuar", 1, true);
            y += dp(72);
            button(c, new RectF(dp(52), y, w - dp(52), y + dp(56)), "rules", "Regras", 5, true);
            y += dp(72);
            button(c, new RectF(dp(52), y, w - dp(52), y + dp(56)), "soundToggle",
                    soundOn ? "Som: ligado" : "Som: desligado", 5, true);
            y += dp(72);
            button(c, new RectF(dp(52), y, w - dp(52), y + dp(56)), "newGame", "Nova mesa", 5, true);
            y += dp(72);
            button(c, new RectF(dp(52), y, w - dp(52), y + dp(56)), "menu", "Menu principal", 5, true);
        }

        private void drawSuggestion(Canvas c, int w, int h) {
            dim(c, w, h);
            RectF r = panel(c, w, h, 220, 260);
            text(c, "💡 " + (suggestion == null ? "Sugestão" : suggestion.title),
                    w / 2f, r.top + dp(44), 19f, GOLD, Paint.Align.CENTER, true);
            if (suggestion != null)
                wrapText(c, suggestion.body, r.left + dp(26), r.top + dp(86),
                        r.width() - dp(52), 15f, 0xFFD8E4F8, dp(23));
            button(c, new RectF(dp(48), r.bottom - dp(70), w - dp(48), r.bottom - dp(18)),
                    "closeOverlay", "Entendido", 1, true);
        }

        // ---------- toque ----------
        @Override public boolean onTouchEvent(MotionEvent ev) {
            float x = ev.getX(), y = ev.getY();
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    lastTouchY = y;
                    if (sliderRect != null && overlay == Overlay.NONE
                            && y >= sliderRect.top - dp(14) && y <= sliderRect.bottom + dp(14)
                            && x >= sliderRect.left - dp(20) && x <= sliderRect.right + dp(20)) {
                        sliderDragging = true;
                        updateSlider(x);
                        return true;
                    }
                    int from = overlay != Overlay.NONE ? overlayButtonStart : 0;
                    for (int i = buttons.size() - 1; i >= from; i--) {
                        Btn b = buttons.get(i);
                        if (b.enabled && b.rect.contains(x, y)) {
                            onButton(b.id);
                            return true;
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (sliderDragging) { updateSlider(x); return true; }
                    if (overlay == Overlay.RULES) {
                        rulesScroll = Math.max(0, Math.min(dp(420), rulesScroll + (lastTouchY - y)));
                        lastTouchY = y;
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    sliderDragging = false;
                    return true;
                default:
                    return true;
            }
        }

        private void updateSlider(float x) {
            if (engine == null || sliderRect == null) return;
            int min = engine.minRaiseTo(0);
            int max = engine.maxRaiseTo(0);
            float frac = (x - sliderRect.left) / sliderRect.width();
            frac = Math.max(0f, Math.min(1f, frac));
            int value = min + Math.round(frac * (max - min));
            int unit = Math.max(1, engine.smallBlind);
            value = Math.max(min, Math.min(max, (value / unit) * unit));
            if (frac > 0.97f) value = max;
            raiseTo = value;
            invalidate();
        }

        private void onButton(String id) {
            if (id.startsWith("bots:")) { numBots = Integer.parseInt(id.substring(5)) + 1; saveSettings(); }
            else if (id.startsWith("diff:")) { difficulty = Integer.parseInt(id.substring(5)); saveSettings(); }
            else if (id.startsWith("stack:")) { stackIdx = Integer.parseInt(id.substring(6)); saveSettings(); }
            else if (id.startsWith("sound:")) { soundOn = id.endsWith(":0"); saveSettings(); }
            else if (id.startsWith("quick:")) {
                int q = Integer.parseInt(id.substring(6));
                int min = engine.minRaiseTo(0), max = engine.maxRaiseTo(0);
                int pot = engine.potTotal(), toCall = engine.toCall(0);
                switch (q) {
                    case 0: raiseTo = min; break;
                    case 1: raiseTo = engine.currentBet + Math.max(engine.minRaise, (pot + toCall) / 2); break;
                    case 2: raiseTo = engine.currentBet + (pot + toCall); break;
                    default: raiseTo = max; break;
                }
                raiseTo = Math.max(min, Math.min(max, raiseTo));
                soundChip();
            }
            else switch (id) {
                case "play": newGame(); break;
                case "rules": rulesScroll = 0; overlay = Overlay.RULES; handler.removeCallbacks(botStep); break;
                case "stats": overlay = Overlay.STATS; break;
                case "pause": overlay = Overlay.PAUSE; handler.removeCallbacks(botStep); break;
                case "resume": overlay = Overlay.NONE; scheduleBots(); break;
                case "closeOverlay":
                    overlay = Overlay.NONE;
                    if (screen == Screen.GAME) scheduleBots();
                    break;
                case "soundToggle": soundOn = !soundOn; saveSettings(); break;
                case "resetStats":
                    prefs.edit().remove("stat_hands").remove("stat_won").remove("stat_biggest")
                            .remove("stat_chips_won").remove("stat_rebuys").apply();
                    break;
                case "menu":
                    handler.removeCallbacks(botStep);
                    overlay = Overlay.NONE;
                    screen = Screen.MENU;
                    break;
                case "newGame": newGame(); break;
                case "nextHand": startHand(); break;
                case "rebuy":
                    engine.addChips(0, STACK_OPTIONS[stackIdx]);
                    prefs.edit().putInt("stat_rebuys", prefs.getInt("stat_rebuys", 0) + 1).apply();
                    startHand();
                    break;
                case "suggest": showSuggestion(); break;
                case "fold": heroAct(PokerEngine.Action.FOLD, 0); break;
                case "check": heroAct(PokerEngine.Action.CHECK, 0); break;
                case "call": heroAct(PokerEngine.Action.CALL, 0); break;
                case "raise":
                    if (raiseTo >= engine.maxRaiseTo(0)) heroAct(PokerEngine.Action.ALL_IN, 0);
                    else heroAct(PokerEngine.Action.RAISE_TO, raiseTo);
                    break;
                default: break;
            }
            invalidate();
        }
    }
}
