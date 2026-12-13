package com.streakstory;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws one frame of a Lottie animation, enough of the format for TikTok's streak story:
 * precompositions, images, shapes (paths, ellipses, rectangles, fills, strokes, trim paths),
 * parenting and eased keyframes. Images are supplied by the caller under their asset ids, so
 * the animation's placeholders become the user's own avatars. Spatial curves of motion paths
 * are taken as straight lines, which a single still frame does not show.
 *
 * TikTok's animation is read from TikTok's own files on the phone; nothing of it is copied
 * into the plugin.
 */
final class Lottie {
    final float width, height, frames;
    private final JSONObject root;
    private final Map<String, JSONObject> assets = new HashMap<String, JSONObject>();
    private Map<String, Bitmap> images;

    Lottie(String json) throws JSONException {
        root = new JSONObject(json);
        width = (float) root.getDouble("w");
        height = (float) root.getDouble("h");
        frames = (float) (root.optDouble("op", 0) - root.optDouble("ip", 0));
        JSONArray list = root.optJSONArray("assets");
        if (list != null) {
            for (int i = 0; i < list.length(); i++) {
                JSONObject a = list.getJSONObject(i);
                assets.put(a.getString("id"), a);
            }
        }
    }

    /**
     * Draws the frame in the animation's own coordinates, 0..width × 0..height, with the given
     * bitmaps in place of the image assets of the same id.
     */
    synchronized void draw(Canvas c, float frame, Map<String, Bitmap> images) throws JSONException {
        this.images = images;
        try {
            layers(c, root.getJSONArray("layers"), frame, new Matrix());
        } finally {
            this.images = null;
        }
    }

    // ---------------------------------------------------------------------------------------

    private void layers(Canvas c, JSONArray layers, float frame, Matrix base) throws JSONException {
        Map<Integer, JSONObject> byIndex = new HashMap<Integer, JSONObject>();
        for (int i = 0; i < layers.length(); i++) {
            JSONObject l = layers.getJSONObject(i);
            if (l.has("ind")) byIndex.put(l.getInt("ind"), l);
        }
        for (int i = layers.length() - 1; i >= 0; i--) { // the first layer is on top
            JSONObject l = layers.getJSONObject(i);
            if (l.optBoolean("hd") || l.optInt("td") != 0) continue;
            if (frame < l.optDouble("ip", -1e9) || frame >= l.optDouble("op", 1e9)) continue;
            int type = l.optInt("ty", -1);
            if (type == 3) continue; // a null: only moves its children

            Matrix m = new Matrix(base);
            m.preConcat(world(l, byIndex, frame));
            float alpha = number(l.getJSONObject("ks"), "o", frame, 100) / 100f;
            if (alpha <= 0) continue;

            int save = alpha < 1f
                    ? c.saveLayerAlpha(null, Math.round(alpha * 255))
                    : c.save();
            if (type == 0) {
                JSONObject asset = assets.get(l.optString("refId"));
                if (asset != null && asset.has("layers")) {
                    float local = (frame - (float) l.optDouble("st", 0)) / (float) l.optDouble("sr", 1);
                    c.concat(m);
                    c.clipRect(0, 0, (float) l.optDouble("w", 1e5), (float) l.optDouble("h", 1e5));
                    layers(c, asset.getJSONArray("layers"), local, new Matrix());
                }
            } else if (type == 2) {
                JSONObject asset = assets.get(l.optString("refId"));
                Bitmap b = images.get(l.optString("refId"));
                if (asset != null && b != null) {
                    c.concat(m);
                    c.drawBitmap(b, null, new RectF(0, 0, (float) asset.getDouble("w"), (float) asset.getDouble("h")),
                            new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
                }
            } else if (type == 4) {
                c.concat(m);
                shapes(c, l.getJSONArray("shapes"), frame, null);
            }
            c.restoreToCount(save);
        }
    }

    /** The layer's transform with all its parents', parent first. */
    private Matrix world(JSONObject l, Map<Integer, JSONObject> byIndex, float frame) throws JSONException {
        Matrix m = transform(l.getJSONObject("ks"), frame);
        JSONObject parent = l.has("parent") ? byIndex.get(l.getInt("parent")) : null;
        for (int guard = 0; parent != null && guard < 32; guard++) {
            m.postConcat(transform(parent.getJSONObject("ks"), frame));
            parent = parent.has("parent") ? byIndex.get(parent.getInt("parent")) : null;
        }
        return m;
    }

    /** position · rotation · scale · −anchor, as After Effects composes them. */
    private Matrix transform(JSONObject ks, float frame) throws JSONException {
        float[] p = position(ks, frame);
        float[] a = vector(ks, "a", frame, new float[]{0, 0});
        float[] s = vector(ks, "s", frame, new float[]{100, 100});
        float r = number(ks, "r", frame, 0);
        Matrix m = new Matrix();
        m.preTranslate(p[0], p[1]);
        if (r != 0) m.preRotate(r);
        m.preScale(s[0] / 100f, s[1] / 100f);
        m.preTranslate(-a[0], -a[1]);
        return m;
    }

    private float[] position(JSONObject ks, float frame) throws JSONException {
        JSONObject p = ks.optJSONObject("p");
        if (p != null && p.optBoolean("s")) {
            return new float[]{number(p, "x", frame, 0), number(p, "y", frame, 0)};
        }
        return vector(ks, "p", frame, new float[]{0, 0});
    }

    // ---------------------------------------------------------------------------------------
    // Shapes. In a group, styles paint the paths listed with them; earlier items are on top.

    private static final class Trim {
        final float start, end, offset;

        Trim(float start, float end, float offset) {
            this.start = start;
            this.end = end;
            this.offset = offset;
        }
    }

    private void shapes(Canvas c, JSONArray items, float frame, Trim inherited) throws JSONException {
        Trim trim = inherited;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            if ("tm".equals(it.optString("ty")) && !it.optBoolean("hd")) {
                trim = new Trim(number(it, "s", frame, 0) / 100f, number(it, "e", frame, 100) / 100f,
                        number(it, "o", frame, 0) / 360f);
            }
        }
        Path path = new Path();
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            if (it.optBoolean("hd")) continue;
            String ty = it.optString("ty");
            if (ty.equals("sh")) bezier(path, value(it.getJSONObject("ks"), frame));
            else if (ty.equals("el")) ellipse(path, it, frame);
            else if (ty.equals("rc")) rectangle(path, it, frame);
        }
        if (trim != null && !path.isEmpty()) path = trimmed(path, trim);

        for (int i = items.length() - 1; i >= 0; i--) {
            JSONObject it = items.getJSONObject(i);
            if (it.optBoolean("hd")) continue;
            String ty = it.optString("ty");
            if (ty.equals("gr")) {
                JSONArray inner = it.getJSONArray("it");
                JSONObject tr = null;
                for (int k = 0; k < inner.length(); k++) {
                    if ("tr".equals(inner.getJSONObject(k).optString("ty"))) tr = inner.getJSONObject(k);
                }
                int save = c.save();
                float alpha = 1f;
                if (tr != null) {
                    c.concat(transform(tr, frame));
                    alpha = number(tr, "o", frame, 100) / 100f;
                }
                if (alpha > 0) {
                    if (alpha < 1f) c.saveLayerAlpha(null, Math.round(alpha * 255));
                    shapes(c, inner, frame, trim);
                }
                c.restoreToCount(save);
            } else if ((ty.equals("fl") || ty.equals("st")) && !path.isEmpty()) {
                paint(c, path, it, ty.equals("st"), frame);
            }
        }
    }

    private void paint(Canvas c, Path path, JSONObject style, boolean stroke, float frame) throws JSONException {
        float[] colour = vector(style, "c", frame, new float[]{0, 0, 0, 1});
        float opacity = number(style, "o", frame, 100) / 100f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.argb(Math.round(255 * opacity * (colour.length > 3 ? colour[3] : 1)),
                Math.round(255 * colour[0]), Math.round(255 * colour[1]), Math.round(255 * colour[2])));
        if (stroke) {
            float w = number(style, "w", frame, 1);
            if (w <= 0) return;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(w);
            int cap = style.optInt("lc", 2), join = style.optInt("lj", 2);
            p.setStrokeCap(cap == 1 ? Paint.Cap.BUTT : cap == 3 ? Paint.Cap.SQUARE : Paint.Cap.ROUND);
            p.setStrokeJoin(join == 1 ? Paint.Join.MITER : join == 3 ? Paint.Join.BEVEL : Paint.Join.ROUND);
            p.setStrokeMiter((float) style.optDouble("ml", 4));
        } else {
            path.setFillType(style.optInt("r", 1) == 2 ? Path.FillType.EVEN_ODD : Path.FillType.WINDING);
        }
        c.drawPath(path, p);
    }

    private static void bezier(Path path, Object value) throws JSONException {
        JSONObject s = value instanceof JSONArray ? ((JSONArray) value).getJSONObject(0) : (JSONObject) value;
        JSONArray v = s.getJSONArray("v"), in = s.getJSONArray("i"), out = s.getJSONArray("o");
        int n = v.length();
        if (n == 0) return;
        path.moveTo(x(v, 0), y(v, 0));
        for (int k = 1; k < n; k++) {
            path.cubicTo(x(v, k - 1) + x(out, k - 1), y(v, k - 1) + y(out, k - 1),
                    x(v, k) + x(in, k), y(v, k) + y(in, k), x(v, k), y(v, k));
        }
        if (s.optBoolean("c")) {
            path.cubicTo(x(v, n - 1) + x(out, n - 1), y(v, n - 1) + y(out, n - 1),
                    x(v, 0) + x(in, 0), y(v, 0) + y(in, 0), x(v, 0), y(v, 0));
            path.close();
        }
    }

    private void ellipse(Path path, JSONObject it, float frame) throws JSONException {
        float[] size = vector(it, "s", frame, new float[]{0, 0});
        float[] at = vector(it, "p", frame, new float[]{0, 0});
        path.addOval(new RectF(at[0] - size[0] / 2, at[1] - size[1] / 2, at[0] + size[0] / 2, at[1] + size[1] / 2),
                Path.Direction.CW);
    }

    private void rectangle(Path path, JSONObject it, float frame) throws JSONException {
        float[] size = vector(it, "s", frame, new float[]{0, 0});
        float[] at = vector(it, "p", frame, new float[]{0, 0});
        float r = Math.min(number(it, "r", frame, 0), Math.min(size[0], size[1]) / 2);
        RectF box = new RectF(at[0] - size[0] / 2, at[1] - size[1] / 2, at[0] + size[0] / 2, at[1] + size[1] / 2);
        if (r > 0) path.addRoundRect(box, r, r, Path.Direction.CW);
        else path.addRect(box, Path.Direction.CW);
    }

    /** Each contour cut to [start, end], shifted by offset, as "trim paths" does. */
    private static Path trimmed(Path path, Trim t) {
        float s = Math.min(t.start, t.end) + t.offset, e = Math.max(t.start, t.end) + t.offset;
        Path out = new Path();
        if (e - s <= 0.0001f) return out;
        PathMeasure pm = new PathMeasure(path, false);
        do {
            float len = pm.getLength();
            if (len <= 0) continue;
            if (e - s >= 0.9999f) {
                pm.getSegment(0, len, out, true);
                continue;
            }
            float a = s - (float) Math.floor(s), b = a + (e - s);
            if (b <= 1f) {
                pm.getSegment(a * len, b * len, out, true);
            } else {
                pm.getSegment(a * len, len, out, true);
                pm.getSegment(0, (b - 1f) * len, out, true);
            }
        } while (pm.nextContour());
        return out;
    }

    // ---------------------------------------------------------------------------------------
    // Values and keyframes.

    private float number(JSONObject owner, String key, float frame, float fallback) throws JSONException {
        if (!owner.has(key)) return fallback;
        Object v = value(owner.get(key), frame);
        if (v instanceof Number) return ((Number) v).floatValue();
        if (v instanceof JSONArray && ((JSONArray) v).length() > 0) return (float) ((JSONArray) v).getDouble(0);
        return fallback;
    }

    private float[] vector(JSONObject owner, String key, float frame, float[] fallback) throws JSONException {
        if (!owner.has(key)) return fallback;
        Object v = value(owner.get(key), frame);
        if (v instanceof Number) {
            float f = ((Number) v).floatValue();
            return new float[]{f, f, f, f};
        }
        if (!(v instanceof JSONArray)) return fallback;
        JSONArray a = (JSONArray) v;
        float[] out = new float[Math.max(a.length(), fallback.length)];
        for (int i = 0; i < out.length; i++) out[i] = i < a.length() ? (float) a.getDouble(i) : fallback[i];
        return out;
    }

    /** A property's value at the frame: a number, an array, or a shape object. */
    private Object value(Object prop, float frame) throws JSONException {
        if (!(prop instanceof JSONObject)) return prop;
        JSONObject p = (JSONObject) prop;
        if (!p.has("k")) return p; // a shape object itself
        Object k = p.get("k");
        if (p.optInt("a") == 0 || !(k instanceof JSONArray) || ((JSONArray) k).length() == 0
                || !(((JSONArray) k).get(0) instanceof JSONObject) || !((JSONArray) k).getJSONObject(0).has("t")) {
            return k;
        }
        JSONArray keys = (JSONArray) k;
        JSONObject first = keys.getJSONObject(0);
        if (frame <= first.getDouble("t")) return startOf(first);
        for (int i = 0; i < keys.length() - 1; i++) {
            JSONObject a = keys.getJSONObject(i), b = keys.getJSONObject(i + 1);
            float t0 = (float) a.getDouble("t"), t1 = (float) b.getDouble("t");
            if (frame >= t1) continue;
            Object from = startOf(a);
            Object to = a.has("e") ? a.get("e") : startOf(b);
            if (a.optInt("h") == 1 || to == null) return from;
            float progress = t1 > t0 ? (frame - t0) / (t1 - t0) : 1f;
            progress = ease(a, progress);
            return mix(from, to, progress);
        }
        JSONObject last = keys.getJSONObject(keys.length() - 1);
        if (last.has("s")) return startOf(last);
        JSONObject before = keys.getJSONObject(Math.max(0, keys.length() - 2));
        return before.has("e") ? before.get("e") : startOf(before);
    }

    private static Object startOf(JSONObject key) throws JSONException {
        return key.has("s") ? key.get("s") : null;
    }

    private static float ease(JSONObject key, float t) throws JSONException {
        JSONObject o = key.optJSONObject("o"), i = key.optJSONObject("i");
        if (o == null || i == null) return t;
        return cubic(first(o, "x"), first(o, "y"), first(i, "x"), first(i, "y"), t);
    }

    private static float first(JSONObject o, String key) throws JSONException {
        Object v = o.get(key);
        return v instanceof JSONArray ? (float) ((JSONArray) v).getDouble(0) : ((Number) v).floatValue();
    }

    /** CSS-style cubic-bezier(x1, y1, x2, y2) at x = t. */
    static float cubic(float x1, float y1, float x2, float y2, float t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        float lo = 0, hi = 1, u = t;
        for (int n = 0; n < 30; n++) {
            u = (lo + hi) / 2;
            float x = bez(x1, x2, u);
            if (Math.abs(x - t) < 1e-5f) break;
            if (x < t) lo = u; else hi = u;
        }
        return bez(y1, y2, u);
    }

    private static float bez(float p1, float p2, float u) {
        float v = 1 - u;
        return 3 * v * v * u * p1 + 3 * v * u * u * p2 + u * u * u;
    }

    private static Object mix(Object a, Object b, float t) throws JSONException {
        if (a instanceof Number && b instanceof Number) {
            return ((Number) a).doubleValue() + (((Number) b).doubleValue() - ((Number) a).doubleValue()) * t;
        }
        if (a instanceof JSONArray && b instanceof JSONArray) {
            JSONArray x = (JSONArray) a, y = (JSONArray) b, out = new JSONArray();
            for (int i = 0; i < x.length(); i++) {
                Object xi = x.get(i), yi = i < y.length() ? y.get(i) : xi;
                out.put(mix(xi, yi, t));
            }
            return out;
        }
        if (a instanceof JSONObject && b instanceof JSONObject) { // a shape: mix its points
            JSONObject x = (JSONObject) a, y = (JSONObject) b, out = new JSONObject();
            for (String key : new String[]{"i", "o", "v"}) {
                if (x.has(key) && y.has(key)) out.put(key, mix(x.get(key), y.get(key), t));
            }
            out.put("c", x.optBoolean("c"));
            return out;
        }
        return t < 1 ? a : b;
    }

    private static float x(JSONArray points, int i) throws JSONException {
        return (float) points.getJSONArray(i).getDouble(0);
    }

    private static float y(JSONArray points, int i) throws JSONException {
        return (float) points.getJSONArray(i).getDouble(1);
    }
}
