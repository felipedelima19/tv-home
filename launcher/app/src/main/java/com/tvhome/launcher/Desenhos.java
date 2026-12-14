package com.tvhome.launcher;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Ícones simples desenhados no código: engrenagem, grade de apps e marca de favorito. */
final class Desenhos {

    static Drawable engrenagem() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float cx = b.exactCenterX(), cy = b.exactCenterY(), r = b.width() / 2f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.14f);
                c.drawCircle(cx, cy, r * 0.58f, p);
                c.drawCircle(cx, cy, r * 0.22f, p);
                p.setStrokeWidth(r * 0.22f);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    c.drawLine(cx + (float) Math.cos(a) * r * 0.66f, cy + (float) Math.sin(a) * r * 0.66f,
                            cx + (float) Math.cos(a) * r * 0.92f, cy + (float) Math.sin(a) * r * 0.92f, p);
                }
            }
        };
    }

    static Drawable grade() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float passo = b.width() / 3f, raio = passo * 0.26f;
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 3; i++)
                    for (int j = 0; j < 3; j++)
                        c.drawCircle(b.left + passo * (i + 0.5f), b.top + passo * (j + 0.5f), raio, p);
            }
        };
    }

    /** Pente de memória: placa com chips e contatos embaixo. */
    static Drawable memoria() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float w = b.width(), h = b.height();
                float x0 = b.left, y0 = b.top + h * 0.22f, x1 = b.right, y1 = b.top + h * 0.72f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w * 0.07f);
                c.drawRoundRect(new android.graphics.RectF(x0, y0, x1, y1), w * 0.06f, w * 0.06f, p);
                p.setStyle(Paint.Style.FILL);
                float cw = w * 0.17f, gap = (w - 4 * cw) / 5f;
                for (int i = 0; i < 4; i++) {
                    float cx = x0 + gap + i * (cw + gap);
                    c.drawRect(cx, y0 + h * 0.12f, cx + cw, y1 - h * 0.12f, p);
                }
                p.setStrokeWidth(w * 0.06f);
                for (int i = 0; i < 7; i++) {
                    float px = x0 + w * (0.12f + i * 0.127f);
                    c.drawLine(px, y1 + h * 0.06f, px, y1 + h * 0.2f, p);
                }
            }
        };
    }

    /** Televisor com pezinho. */
    static Drawable tv() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float w = b.width(), h = b.height();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w * 0.08f);
                c.drawRoundRect(new android.graphics.RectF(b.left, b.top + h * 0.1f, b.right, b.top + h * 0.74f), w * 0.08f, w * 0.08f, p);
                c.drawLine(b.left + w * 0.3f, b.top + h * 0.92f, b.left + w * 0.7f, b.top + h * 0.92f, p);
            }
        };
    }

    /** Câmera de vídeo: corpo com lente e visor triangular. */
    static Drawable camera() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float w = b.width(), h = b.height();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w * 0.08f);
                p.setStrokeJoin(Paint.Join.ROUND);
                c.drawRoundRect(new android.graphics.RectF(b.left + w * 0.04f, b.top + h * 0.26f, b.left + w * 0.68f, b.top + h * 0.78f), w * 0.1f, w * 0.1f, p);
                android.graphics.Path t = new android.graphics.Path();
                t.moveTo(b.left + w * 0.68f, b.top + h * 0.44f);
                t.lineTo(b.right - w * 0.04f, b.top + h * 0.3f);
                t.lineTo(b.right - w * 0.04f, b.top + h * 0.74f);
                t.lineTo(b.left + w * 0.68f, b.top + h * 0.6f);
                c.drawPath(t, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(b.left + w * 0.36f, b.top + h * 0.52f, w * 0.1f, p);
            }
        };
    }

    /** Gota de chuva. */
    static Drawable gota() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float w = b.width(), h = b.height(), cx = b.exactCenterX();
                float r = w * 0.36f, cy = b.bottom - r - h * 0.04f;
                android.graphics.Path p2 = new android.graphics.Path();
                p2.moveTo(cx, b.top + h * 0.04f);
                p2.quadTo(cx + r * 1.05f, cy - r * 0.55f, cx + r, cy);
                p2.arcTo(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), 0, 180);
                p2.quadTo(cx - r * 1.05f, cy - r * 0.55f, cx, b.top + h * 0.04f);
                p.setStyle(Paint.Style.FILL);
                c.drawPath(p2, p);
            }
        };
    }

    static Drawable marca() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float w = b.width();
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.BRANCO);
                c.drawCircle(b.exactCenterX(), b.exactCenterY(), w / 2f, p);
                p.setColor(0xFF000000);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w * 0.12f);
                p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(b.left + w * 0.28f, b.top + w * 0.52f, b.left + w * 0.44f, b.top + w * 0.68f, p);
                c.drawLine(b.left + w * 0.44f, b.top + w * 0.68f, b.left + w * 0.74f, b.top + w * 0.36f, p);
                p.setColor(Ui.BRANCO);
            }
        };
    }

    /** Lua crescente cheia: "dormindo" ligado. */
    static Drawable lua() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float r = b.width() * 0.44f, cx = b.exactCenterX(), cy = b.exactCenterY();
                android.graphics.Path lua = new android.graphics.Path();
                lua.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
                android.graphics.Path corte = new android.graphics.Path();
                corte.addCircle(cx + r * 0.55f, cy - r * 0.35f, r * 0.85f, android.graphics.Path.Direction.CW);
                lua.op(corte, android.graphics.Path.Op.DIFFERENCE);
                p.setStyle(Paint.Style.FILL);
                c.drawPath(lua, p);
            }
        };
    }

    /** Sol com raios: "dormindo" desligado. */
    static Drawable sol() {
        return new Base() {
            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float r = b.width() / 2f, cx = b.exactCenterX(), cy = b.exactCenterY();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.14f);
                c.drawCircle(cx, cy, r * 0.42f, p);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    c.drawLine(cx + (float) Math.cos(a) * r * 0.66f, cy + (float) Math.sin(a) * r * 0.66f,
                            cx + (float) Math.cos(a) * r * 0.92f, cy + (float) Math.sin(a) * r * 0.92f, p);
                }
            }
        };
    }

    private abstract static class Base extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Base() {
            p.setColor(Ui.BRANCO);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private Desenhos() {}
}
