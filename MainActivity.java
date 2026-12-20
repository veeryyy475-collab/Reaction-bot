package com.reaction.trainer;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Random;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new GameView(this));
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }
}

class GameView extends View {

    static final int MENU = 0, PLAY = 1, OVER = 2;
    static final String[] NAMES = {"Базовый", "Средний", "Профессиональный"};
    // Сложность: время «замаха» бота (сек), скорость его пули, пауза между выстрелами, скорость ходьбы
    static final float[] WIND = {0.90f, 0.65f, 0.45f};
    static final float[] BOT_BULLET = {420f, 600f, 820f};
    static final float[] BOT_CD = {2.2f, 1.6f, 1.1f};
    static final float[] BOT_SPEED = {200f, 290f, 380f};

    static final float PR = 44f;    // радиус головы
    static final float BR = 14f;    // радиус пули
    static final int MAX_HP = 3;

    static class Bullet {
        float x, y, vx, vy;
        boolean mine;
    }

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Random rnd = new Random();
    final ArrayList<Bullet> bullets = new ArrayList<>();
    final Path path = new Path();
    final RectF rect = new RectF();

    float W = 1, H = 1, u = 1;
    long last;

    int state = MENU;
    int diff = 1;
    boolean won;

    // игрок
    float px, py, pCd, pFlash;
    int php;
    // бот
    float bx, by, bFlash;
    int bhp;
    float bCd, bWind, lockX, lockY, strafeT;
    int strafeDir;
    boolean winding;

    // джойстики
    int movePtr = -1, aimPtr = -1;
    float mvx, mvy;     // движение, длина 0..1
    float aimx, aimy;   // прицел, длина 0..1

    // статистика
    boolean rtArmed;
    float rtT, rtSum;
    int rtCnt, botShots, dodged;

    GameView(Context ctx) {
        super(ctx);
        last = System.nanoTime();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w;
        H = h;
        u = h / 1000f;
    }

    // ---------- геометрия ----------
    float stickR() { return 140f * u; }
    float lx() { return 0.115f * W; }
    float rx() { return W - 0.115f * W; }
    float sy() { return 0.80f * H; }

    float[] btn(int i) {
        float w = 620f * u, h = 120f * u;
        float top = H * 0.36f + i * (h + 30f * u);
        return new float[]{W / 2 - w / 2, top, W / 2 + w / 2, top + h};
    }

    static float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    // ---------- игра ----------
    void startGame(int d) {
        diff = d;
        state = PLAY;
        php = MAX_HP;
        bhp = MAX_HP;
        px = W / 2;
        py = H * 0.80f;
        bx = W / 2;
        by = H * 0.14f;
        bullets.clear();
        pCd = 0;
        bCd = 1.5f;
        winding = false;
        strafeT = 0;
        strafeDir = 0;
        pFlash = 0;
        bFlash = 0;
        mvx = mvy = aimx = aimy = 0;
        movePtr = -1;
        aimPtr = -1;
        rtArmed = false;
        rtSum = 0;
        rtCnt = 0;
        botShots = 0;
        dodged = 0;
    }

    void shootPlayer() {
        if (pCd > 0) return;
        float dx, dy;
        float m = (float) Math.sqrt(aimx * aimx + aimy * aimy);
        if (m < 0.25f) {
            dx = bx - px;
            dy = by - py;
        } else {
            dx = aimx;
            dy = aimy;
        }
        float l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 0.0001f) return;
        Bullet b = new Bullet();
        b.x = px;
        b.y = py;
        b.vx = dx / l * 900f * u;
        b.vy = dy / l * 900f * u;
        b.mine = true;
        bullets.add(b);
        pCd = 0.5f;
    }

    void update(float dt) {
        float r = PR * u;
        float br = BR * u;

        if (pCd > 0) pCd -= dt;
        if (pFlash > 0) pFlash -= dt;
        if (bFlash > 0) bFlash -= dt;

        // ходьба игрока (только нижняя половина поля)
        float sp = 430f * u;
        px += mvx * sp * dt;
        py += mvy * sp * dt;
        px = clamp(px, r, W - r);
        py = clamp(py, H * 0.5f + r, H - 2.1f * r);
        float mag = (float) Math.sqrt(mvx * mvx + mvy * mvy);

        // бот (только верхняя половина поля)
        if (!winding) {
            strafeT -= dt;
            if (strafeT <= 0) {
                strafeDir = rnd.nextInt(3) - 1;
                strafeT = 0.4f + rnd.nextFloat() * 0.8f;
            }
            bx += strafeDir * BOT_SPEED[diff] * u * dt;
            bx = clamp(bx, r, W - r);
            bCd -= dt;
            if (bCd <= 0) {
                winding = true;
                bWind = 0;
                float dx = px - bx, dy = py - by;
                float l = (float) Math.sqrt(dx * dx + dy * dy);
                if (l < 1) l = 1;
                lockX = dx / l;
                lockY = dy / l;
                rtArmed = mag < 0.15f;
                rtT = 0;
            }
        } else {
            bWind += dt;
            if (rtArmed) {
                rtT += dt;
                if (mag > 0.3f) {
                    rtSum += rtT * 1000f;
                    rtCnt++;
                    rtArmed = false;
                }
            }
            if (bWind >= WIND[diff]) {
                Bullet b = new Bullet();
                b.x = bx;
                b.y = by;
                b.vx = lockX * BOT_BULLET[diff] * u;
                b.vy = lockY * BOT_BULLET[diff] * u;
                b.mine = false;
                bullets.add(b);
                botShots++;
                winding = false;
                rtArmed = false;
                bCd = BOT_CD[diff];
            }
        }

        // пули
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet b = bullets.get(i);
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            boolean remove = false;
            if (b.mine) {
                float dx = b.x - bx, dy = b.y - by;
                if (Math.sqrt(dx * dx + dy * dy) < r * 1.1f + br) {
                    bhp--;
                    bFlash = 0.2f;
                    remove = true;
                }
            } else {
                float dx = b.x - px, dy = b.y - py;
                if (Math.sqrt(dx * dx + dy * dy) < r * 1.1f + br) {
                    php--;
                    pFlash = 0.2f;
                    remove = true;
                }
            }
            if (!remove && (b.x < -50 || b.x > W + 50 || b.y < -50 || b.y > H + 50)) {
                remove = true;
                if (!b.mine) dodged++;
            }
            if (remove) bullets.remove(i);
        }

        if (php <= 0 || bhp <= 0) {
            won = bhp <= 0 && php > 0;
            state = OVER;
            mvx = mvy = aimx = aimy = 0;
            movePtr = -1;
            aimPtr = -1;
        }
    }

    // ---------- касания ----------
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            int i = e.getActionIndex();
            down(e.getPointerId(i), e.getX(i), e.getY(i));
        } else if (a == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                move(e.getPointerId(i), e.getX(i), e.getY(i));
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            up(e.getPointerId(e.getActionIndex()), true);
        } else if (a == MotionEvent.ACTION_CANCEL) {
            up(movePtr, false);
            up(aimPtr, false);
        }
        return true;
    }

    void down(int id, float x, float y) {
        if (state == MENU) {
            for (int i = 0; i < 3; i++) {
                float[] b = btn(i);
                if (x >= b[0] && x <= b[2] && y >= b[1] && y <= b[3]) {
                    startGame(i);
                    return;
                }
            }
        } else if (state == OVER) {
            state = MENU;
        } else if (state == PLAY) {
            float R = stickR() * 1.6f;
            if (movePtr == -1 && dist(x, y, lx(), sy()) < R) {
                movePtr = id;
                move(id, x, y);
            } else if (aimPtr == -1 && dist(x, y, rx(), sy()) < R) {
                aimPtr = id;
                move(id, x, y);
            }
        }
    }

    void move(int id, float x, float y) {
        if (state != PLAY) return;
        if (id == movePtr) {
            float[] v = stick(x - lx(), y - sy());
            mvx = v[0];
            mvy = v[1];
        } else if (id == aimPtr) {
            float[] v = stick(x - rx(), y - sy());
            aimx = v[0];
            aimy = v[1];
        }
    }

    void up(int id, boolean fire) {
        if (id == -1) return;
        if (id == movePtr) {
            movePtr = -1;
            mvx = 0;
            mvy = 0;
        } else if (id == aimPtr) {
            aimPtr = -1;
            if (fire && state == PLAY) shootPlayer();
            aimx = 0;
            aimy = 0;
        }
    }

    float[] stick(float dx, float dy) {
        float R = stickR();
        float m = (float) Math.sqrt(dx * dx + dy * dy);
        if (m > R) {
            dx = dx / m * R;
            dy = dy / m * R;
        }
        return new float[]{dx / R, dy / R};
    }

    static float dist(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2, dy = y1 - y2;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    // ---------- рисование ----------
    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = Math.min(0.033f, (now - last) / 1e9f);
        last = now;

        c.drawColor(Color.WHITE);

        if (state == MENU) {
            drawMenu(c);
        } else {
            if (state == PLAY) update(dt);
            drawGame(c);
            if (state == OVER) drawOver(c);
        }
        postInvalidateOnAnimation();
    }

    void text(Canvas c, String s, float x, float y, float size, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, x, y, p);
    }

    void drawMenu(Canvas c) {
        text(c, "РЕАКЦИЯ", W / 2, H * 0.17f, 95f * u, Color.BLACK);
        text(c, "от 200 мс до 150 мс", W / 2, H * 0.25f, 40f * u, Color.GRAY);
        for (int i = 0; i < 3; i++) {
            float[] b = btn(i);
            rect.set(b[0], b[1], b[2], b[3]);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6f * u);
            p.setColor(Color.BLACK);
            c.drawRoundRect(rect, 30f * u, 30f * u, p);
            text(c, NAMES[i], W / 2, b[1] + 78f * u, 46f * u, Color.BLACK);
        }
    }

    void person(Canvas c, float x, float y, float r, boolean flash) {
        float bw = r * 0.62f, top = y + r * 0.8f, bot = y + r * 1.9f;
        path.reset();
        path.moveTo(x - bw, top);
        path.lineTo(x - bw, bot);
        path.quadTo(x - bw * 0.5f, bot - r * 0.4f, x, bot);
        path.quadTo(x + bw * 0.5f, bot - r * 0.4f, x + bw, bot);
        path.lineTo(x + bw, top);
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5f * u);
        p.setColor(Color.BLACK);
        c.drawPath(path, p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(flash ? Color.rgb(255, 190, 190) : Color.WHITE);
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(8f * u);
        p.setColor(Color.BLACK);
        c.drawCircle(x, y, r, p);
    }

    void hearts(Canvas c, float cx, float y, int hp) {
        float gap = 34f * u;
        for (int i = 0; i < MAX_HP; i++) {
            float x = cx + (i - (MAX_HP - 1) / 2f) * gap;
            p.setStrokeWidth(4f * u);
            p.setColor(Color.BLACK);
            p.setStyle(i < hp ? Paint.Style.FILL : Paint.Style.STROKE);
            c.drawCircle(x, y, 11f * u, p);
        }
    }

    void drawGame(Canvas c) {
        float r = PR * u;

        // линия посередине
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3f * u);
        p.setColor(Color.rgb(225, 225, 225));
        c.drawLine(0, H * 0.5f, W, H * 0.5f, p);

        // линия прицела бота (кроме профессионального уровня)
        if (winding && diff < 2) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4f * u);
            p.setColor(Color.argb(90, 220, 0, 0));
            c.drawLine(bx, by, bx + lockX * H * 1.6f, by + lockY * H * 1.6f, p);
        }

        // линия прицела игрока
        float am = (float) Math.sqrt(aimx * aimx + aimy * aimy);
        if (aimPtr != -1 && am >= 0.25f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4f * u);
            p.setColor(Color.argb(120, 0, 0, 0));
            c.drawLine(px, py, px + aimx / am * 300f * u, py + aimy / am * 300f * u, p);
        }

        // персонажи
        person(c, bx, by, r, bFlash > 0);
        person(c, px, py, r, pFlash > 0);

        // замах бота: красное кольцо заполняется
        if (winding) {
            float sweep = 360f * Math.min(1f, bWind / WIND[diff]);
            float rr = r + 16f * u;
            rect.set(bx - rr, by - rr, bx + rr, by + rr);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(8f * u);
            p.setColor(Color.rgb(220, 0, 0));
            c.drawArc(rect, -90f, sweep, false, p);
        }

        // пули
        for (int i = 0; i < bullets.size(); i++) {
            Bullet b = bullets.get(i);
            p.setStyle(Paint.Style.FILL);
            p.setColor(b.mine ? Color.BLACK : Color.rgb(220, 0, 0));
            c.drawCircle(b.x, b.y, BR * u, p);
        }

        // здоровье
        hearts(c, W / 2, 34f * u, bhp);
        hearts(c, W / 2, H - 34f * u, php);

        // джойстики
        stickDraw(c, lx(), sy(), mvx, mvy, true);
        stickDraw(c, rx(), sy(), aimx, aimy, false);

        // перезарядка атаки
        if (pCd > 0) {
            float k = pCd / 0.5f;
            rect.set(rx() - 30f * u, sy() - 30f * u, rx() + 30f * u, sy() + 30f * u);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f * u);
            p.setColor(Color.GRAY);
            c.drawArc(rect, -90f, 360f * k, false, p);
        }
    }

    void stickDraw(Canvas c, float cx, float cy, float vx, float vy, boolean move) {
        float R = stickR();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5f * u);
        p.setColor(Color.argb(150, 0, 0, 0));
        c.drawCircle(cx, cy, R, p);
        float kx = cx + vx * R, ky = cy + vy * R;
        p.setStrokeWidth(4f * u);
        c.drawCircle(kx, ky, R * 0.42f, p);
        if (move) {
            // стрелки в центре джойстика движения
            float s = R * 0.20f;
            for (int i = 0; i < 4; i++) {
                int dx = i == 0 ? 0 : (i == 1 ? 1 : (i == 2 ? 0 : -1));
                int dy = i == 0 ? -1 : (i == 1 ? 0 : (i == 2 ? 1 : 0));
                float tx = kx + dx * s, ty = ky + dy * s;
                path.reset();
                path.moveTo(tx + dx * s * 0.45f, ty + dy * s * 0.45f);
                path.lineTo(tx - dy * s * 0.4f - dx * s * 0.3f, ty + dx * s * 0.4f - dy * s * 0.3f);
                path.lineTo(tx + dy * s * 0.4f - dx * s * 0.3f, ty - dx * s * 0.4f - dy * s * 0.3f);
                path.close();
                c.drawPath(path, p);
            }
        }
    }

    void drawOver(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb(225, 255, 255, 255));
        c.drawRect(0, 0, W, H, p);
        text(c, won ? "ПОБЕДА" : "ПОРАЖЕНИЕ", W / 2, H * 0.28f, 90f * u, Color.BLACK);
        String rt = rtCnt > 0 ? "Средняя реакция: " + Math.round(rtSum / rtCnt) + " мс" : "Средняя реакция: —";
        text(c, rt, W / 2, H * 0.46f, 48f * u, Color.BLACK);
        text(c, "Уклонился: " + dodged + " из " + botShots, W / 2, H * 0.56f, 48f * u, Color.BLACK);
        text(c, NAMES[diff], W / 2, H * 0.66f, 40f * u, Color.GRAY);
        text(c, "Нажми, чтобы вернуться в меню", W / 2, H * 0.82f, 36f * u, Color.GRAY);
    }
}
