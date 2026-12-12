package com.emre.notlarim;

import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

/** Bugün ve Ara widget'larının kaydırılabilir listeleri. */
public class ListService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new F(getApplicationContext(), intent.getStringExtra("kind"), intent.getIntExtra("wid", 0));
    }

    /** Liste satırı: başlık (h) ya da sonuç. */
    static class Row { String ymd = ""; boolean head, photo, sub; int depth; String title, snip, path, tab, file, tid, line, big, col, ckey; int pri = 4, lvl = 0; }

    static CharSequence hl(String s, String q) {
        if (s == null) return "";
        SpannableString sp = new SpannableString(s);
        if (q == null || q.isEmpty()) return sp;
        String low = s.toLowerCase(Store.TR), ql = q.toLowerCase(Store.TR);
        if (low.length() != s.length()) return sp;
        int i = low.indexOf(ql);
        while (i >= 0 && i + ql.length() <= s.length()) {
            sp.setSpan(new BackgroundColorSpan(Color.parseColor("#FDE047")), i, i + ql.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sp.setSpan(new ForegroundColorSpan(Color.BLACK), i, i + ql.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sp.setSpan(new StyleSpan(Typeface.BOLD), i, i + ql.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            i = low.indexOf(ql, i + ql.length());
        }
        return sp;
    }

    static class F implements RemoteViewsFactory {
        final Context c; final String kind; final int wid;
        List<Row> rows = new ArrayList<>(); String q = ""; float sc = 1f; boolean dark = false, compact = false;

        static String pj(Store.Task t) { return t.proj != null ? t.proj : t.file == null ? "" : t.file.replaceAll("\\.md$", ""); }
        static int dgroupOrd(Store.Task t, String td) { if (t.date.equals("9999")) return Integer.MAX_VALUE; if (t.over) return 0; return Integer.parseInt(t.date.replace("-", "")) - 20000000; }
        static String dgroup(Store.Task t, String td) { if (t.date.equals("9999")) return "Tarihsiz"; if (t.over) return "Gecikmiş"; if (t.date.equals(td)) return "Bugün"; if (t.date.equals(Store.day(1))) return "Yarın"; String[] d = Store.dueLabel(t.date, null); return d != null ? d[0] : t.date; }

        F(Context c, String kind, int wid) { this.c = c; this.kind = kind == null ? "search" : kind; this.wid = wid; }

        @Override public void onCreate() {}
        @Override public void onDestroy() {}
        @Override public int getCount() { return rows.size(); }
        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 7; }
        @Override public long getItemId(int p) {
            if (p >= rows.size()) return p;
            Row r = rows.get(p);
            long h = java.util.Objects.hash(kind, r.ymd, r.head, r.title, r.snip, r.tid, r.path, r.big, r.col, r.pri, r.lvl, sc, dark, compact, q);
            return (h << 12) ^ p;
        }
        @Override public boolean hasStableIds() { return true; }

        @Override
        public void onDataSetChanged() {
            List<Row> out = new ArrayList<>();
            sc = Store.scale(c);
            try {
                if (kind.equals("pano")) {
                    String fl = c.getSharedPreferences("n", Context.MODE_PRIVATE).getString("pw_f_" + wid, "");
                    java.util.regex.Pattern ck = java.util.regex.Pattern.compile("^\\s*(?:[-*+]|\\d+\\.)\\s+\\[( |x|X)\\]\\s*(.*)$");
                    java.util.regex.Pattern rp = java.util.regex.Pattern.compile("📅\\s?(\\d{4}-\\d{2}-\\d{2})(?:\\s*⏰\\s?(\\d{1,2}:\\d{2}))?");
                    int nn = 0;
                    for (Store.PNote n : Store.pano(c)) {
                        if (fl.equals("*pin") && !n.pinned) continue;
                        if (fl.startsWith("t:")) { boolean ok = false; for (String t : n.tags) if (t.equalsIgnoreCase(fl.substring(2))) ok = true; if (!ok) continue; }
                        if (fl.startsWith("n:") && !n.path.equals(fl.substring(2))) continue;
                        if (++nn > 30) break;
                        java.util.Set<String> cols = c.getSharedPreferences("n", Context.MODE_PRIVATE).getStringSet("pwcol", new java.util.HashSet<>());
                        java.util.regex.Pattern ck2 = java.util.regex.Pattern.compile("^([ \\t]*)(?:[-*+]|\\d+\\.)\\s+\\[( |x|X)\\]\\s*(.*)$");
                        StringBuilder sb = new StringBuilder(); List<List<Row>> groups = new ArrayList<>(); int ci = -1, bl = 0, cnt = 0;
                        for (String l : n.body.split("\n")) {
                            java.util.regex.Matcher m = ck2.matcher(l);
                            if (m.matches()) {
                                ci++;
                                int ind = m.group(1).replace("\t", "  ").length() / 2;
                                Row r = new Row(); r.title = Store.plainLine(m.group(3)); r.tid = String.valueOf(ci); r.path = n.path; r.pri = m.group(2).equals(" ") ? 4 : 0; r.tab = "pano"; r.lvl = ind;
                                java.util.regex.Matcher rm = rp.matcher(m.group(3));
                                r.big = rm.find() ? "⏰ " + (rm.group(1).equals(Store.today()) ? "Bugün" : rm.group(1).substring(8) + "." + rm.group(1).substring(5, 7)) + (rm.group(2) != null ? " " + rm.group(2) : "") : "";
                                if (ind == 0 || groups.isEmpty()) { List<Row> g = new ArrayList<>(); g.add(r); groups.add(g); } else groups.get(groups.size() - 1).add(r);
                            } else if (!l.trim().isEmpty() && bl < 5) { String pl0 = Store.plainLine(l); if (!pl0.isEmpty()) { sb.append(pl0).append('\n'); bl++; } }
                        }
                        Row h = new Row(); h.big = "note"; h.title = n.title.isEmpty() ? "" : (n.pinned ? "📌 " : "") + n.title; h.snip = sb.toString().trim(); h.path = n.path; h.col = n.color; h.tab = "pano";
                        if (!fl.startsWith("n:")) {
                            // tüm notlar / etiket: her not tek kart (başlık + kısa önizleme + liste özeti); listenin tamamı seçili notta
                            int tot = 0, dn0 = 0; List<String> open = new ArrayList<>();
                            for (List<Row> g : groups) for (Row x : g) { tot++; if (x.pri == 0) dn0++; else if (open.size() < 5 && x.lvl == 0) open.add("☐  " + x.title); }
                            h.big = "card"; h.lvl = n.pinned ? 1 : 0; h.title = Store.plainLine(n.title); h.file = n.img;
                            if (h.title.isEmpty()) {
                                String sn = h.snip; int nl = sn.indexOf('\n');
                                if (sn.isEmpty() && open.isEmpty() && n.img == null) h.title = "Başlıksız not";
                            }
                            StringBuilder pv = new StringBuilder(h.snip);
                            String[] pl = pv.toString().split("\n"); if (pl.length > 3) { pv = new StringBuilder(); for (int z = 0; z < 3; z++) pv.append(z > 0 ? "\n" : "").append(pl[z]); pv.append(" …"); }
                            for (String o : open) pv.append(pv.length() > 0 ? "\n" : "").append(o);
                            if (dn0 > 0) pv.append(pv.length() > 0 ? "\n" : "").append("+ ").append(dn0).append(" işaretli öğe");
                            h.snip = pv.toString();
                            out.add(h);
                            continue;
                        }
                        if (!h.title.isEmpty() || !h.snip.isEmpty()) out.add(h);
                        List<Row> dn = new ArrayList<>(); int dc = 0;
                        for (List<Row> g : groups) {
                            Row p = g.get(0);
                            boolean kids = g.size() > 1;
                            String key = n.path + "#" + p.title;
                            boolean col = kids && cols.contains(key);
                            if (kids) { p.ckey = key; int open = 0; for (int x = 1; x < g.size(); x++) if (g.get(x).pri != 0) open++; p.big = (p.big.isEmpty() ? "" : p.big + "  ") + (col ? "▸ " + (g.size() - 1) + " alt öğe" : "▾ alt öğeleri gizle"); }
                            List<Row> dst = p.pri == 0 ? dn : out;
                            if (p.pri == 0) dc++;
                            if (cnt >= 40) continue;
                            dst.add(p); cnt++;
                            if (!col) for (int x = 1; x < g.size() && cnt < 40; x++) { dst.add(g.get(x)); cnt++; }
                        }
                        if (!dn.isEmpty()) { Row ch = new Row(); ch.head = true; ch.big = "ckh"; ch.title = "✓  " + dc + " işaretli öğe"; ch.path = n.path; ch.tab = "pano"; out.add(ch); out.addAll(dn); }
                    }
                } else if (kind.equals("counters")) {
                    for (Store.Counter k : Store.counters(c)) {
                        Row r = new Row(); r.title = (k.pin ? "📌 " : "") + k.title; r.big = k.big; r.ymd = k.ymd == null ? "" : k.ymd; r.snip = k.sub; r.tab = k.path != null ? "pano" : "sayaclar"; r.path = k.path; out.add(r);
                    }
                } else if (kind.equals("kalan")) {
                    for (String[] z : Store.zen9(c)) if (!z[2].equals("1")) {
                        Row r = new Row(); r.title = z[1]; r.tid = z[0]; r.pri = 4; r.big = ""; r.tab = "mandala"; out.add(r);
                    }
                } else if (kind.equals("mandala")) {
                    for (String[] z : Store.zen9(c)) if (!z[2].equals("1")) {
                        Row r = new Row(); r.title = z[1]; r.tid = z[0]; r.pri = z[2].equals("1") ? 0 : 4; r.big = ""; r.tab = "mandala"; out.add(r);
                    }
                } else if (kind.equals("today")) {
                    String src = TodayWidget.src(c, wid), td = Store.today(), gm = TodayWidget.grp(c, wid), so = TodayWidget.sort(c, wid);
                    dark = TodayWidget.dark(c, wid); compact = TodayWidget.compact(c, wid); sc = sc * TodayWidget.size(c, wid);
                    List<Store.Task> ts = Store.tasks(c, src);
                    final java.text.Collator col = java.text.Collator.getInstance(new java.util.Locale("tr"));
                    java.util.Comparator<Store.Task> key = so.equals("pri") ? (a, b) -> a.pri != b.pri ? Integer.compare(a.pri, b.pri) : a.date.compareTo(b.date)
                            : so.equals("name") ? (a, b) -> col.compare(a.title, b.title)
                            : (a, b) -> { int x = a.date.compareTo(b.date); if (x != 0) return x; if (a.pri != b.pri) return Integer.compare(a.pri, b.pri); return (a.time == null ? "99" : a.time).compareTo(b.time == null ? "99" : b.time); };
                    java.util.Comparator<Store.Task> gk = gm.equals("pri") ? (a, b) -> Integer.compare(a.pri, b.pri)
                            : gm.equals("proj") ? (a, b) -> col.compare(pj(a), pj(b))
                            : gm.equals("date") ? (a, b) -> dgroupOrd(a, td) - dgroupOrd(b, td) : (a, b) -> 0;
                    java.util.Collections.sort(ts, gk.thenComparing(key));
                    String last = null;
                    boolean anyPano = false; for (Store.Task t : ts) if (t.file != null && t.file.startsWith("Pano/")) anyPano = true;
                    boolean hasCache = Store.gvRead(c) != null;
                    for (Store.Task t : ts) {
                        String g = gm.equals("pri") ? (t.pri < 4 ? "Öncelik " + t.pri : "Önceliksiz") : gm.equals("proj") ? pj(t) : gm.equals("date") ? dgroup(t, td) : null;
                        if (g != null && !g.equals(last)) { Row h = new Row(); h.head = true; h.title = g; h.tab = "gorevler"; out.add(h); last = g; }
                        Row r = new Row();
                        r.title = t.title; r.pri = t.pri;
                        String[] dl = Store.dueLabel(t.date, t.time);
                        StringBuilder sb = new StringBuilder();
                        if (dl != null) { sb.append("▢ ").append(dl[0]); r.col = dl[1]; }
                        if (t.rec) sb.append(sb.length() > 0 ? "  " : "").append("↻");
                        if (t.subAll > 0) sb.append(sb.length() > 0 ? "  " : "").append("⤷ ").append(t.subDone).append("/").append(t.subAll);
                        r.snip = sb.toString();
                        String p = pj(t);
                        r.big = gm.equals("proj") || p.equals("Gelen Kutusu") ? "" : "# " + p;
                        r.tab = "gorevler"; r.file = t.file; r.tid = t.id; r.line = t.raw; if (t.file != null && t.file.startsWith("Pano/")) { r.tab = "pano"; r.path = new java.io.File(Store.root(c), t.file).getAbsolutePath(); } else if (t.file != null && t.file.startsWith("gv:")) r.tab = "pano";
                        out.add(r);
                        for (Store.Task sk : t.subs) {
                            Row sr = new Row(); sr.sub = true; sr.depth = Math.max(1, sk.ind - t.ind); sr.title = sk.title; sr.pri = sk.pri;
                            String[] sdl = Store.dueLabel(sk.date, sk.time);
                            if (sdl != null) { sr.snip = sdl[0]; sr.col = sdl[1]; }
                            sr.big = ""; sr.tab = r.tab; sr.path = r.path; sr.file = sk.file; sr.tid = sk.id; sr.line = sk.raw;
                            out.add(sr);
                        }
                    }
                    {
                        Row st = new Row(); st.tid = "__stat"; st.tab = "pano"; st.big = ""; st.pri = 4;
                        android.content.SharedPreferences gsp = c.getSharedPreferences("n", Context.MODE_PRIVATE);
                        if (!hasCache) { st.title = "Görevler henüz alınmadı"; st.snip = "Notlarım'ı bir kez aç (yeni sürüm görevleri buraya gönderir)"; }
                        else { st.title = ""; st.snip = "Güncellendi " + new java.text.SimpleDateFormat("d MMM HH:mm", new java.util.Locale("tr")).format(new java.util.Date(gsp.getLong("gvAt", 0))) + " · " + gsp.getInt("gvN", 0) + " görev notu · " + ts.size() + " görev"; }
                        try { st.snip += " · v" + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { }
                        out.add(st);
                    }
                } else {
                    q = c.getSharedPreferences("n", Context.MODE_PRIVATE).getString("q", "");
                    String app = null;
                    List<Store.Hit> hs = Store.search(c, q, SearchWidget.MAX);
                    int[] cnt = new int[Store.ORDER.length + 1];
                    for (Store.Hit h : hs) cnt[Math.min(Store.idx(h.app), Store.ORDER.length)]++;
                    for (Store.Hit h : hs) {
                        if (!h.app.equals(app)) {
                            Row hr = new Row(); hr.head = true; hr.tab = h.tab;
                            hr.title = h.app.toUpperCase(Store.TR) + "  ·  " + cnt[Math.min(Store.idx(h.app), Store.ORDER.length)];
                            out.add(hr); app = h.app;
                        }
                        Row r = new Row(); r.title = h.title; r.snip = (h.photo ? "📷 " : "") + h.snip; r.path = h.path; r.tab = h.tab; r.photo = h.photo;
                        out.add(r);
                    }
                }
            } catch (Throwable e) { Row r = new Row(); r.title = "Okunamadı: " + e.getMessage(); out.add(r); }
            rows = out;
        }

        /** Kart görseli: küçültülmüş, üst köşeleri yuvarlatılmış. */
        android.graphics.Bitmap cardImg(String path) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeFile(path, o);
                if (o.outWidth <= 0) return null;
                int ss = 1; while (o.outWidth / (ss * 2) >= 560) ss *= 2;
                o = new BitmapFactory.Options(); o.inSampleSize = ss; android.graphics.Bitmap b = BitmapFactory.decodeFile(path, o);
                if (b == null) return null;
                try { int rot = new android.media.ExifInterface(path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1); int dg = rot == 6 ? 90 : rot == 3 ? 180 : rot == 8 ? 270 : 0; if (dg != 0) { android.graphics.Matrix mx = new android.graphics.Matrix(); mx.postRotate(dg); b = android.graphics.Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), mx, true); } } catch (Throwable t) { }
                int w = Math.min(560, b.getWidth()), h = Math.round(b.getHeight() * (w / (float) b.getWidth()));
                int maxH = Math.round(w * 0.75f), oh = Math.min(h, maxH);
                android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(w, oh, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas cv = new android.graphics.Canvas(out);
                float rad = 18 * c.getResources().getDisplayMetrics().density * (w / (float) Math.max(1, c.getResources().getDisplayMetrics().widthPixels - Math.round(40 * c.getResources().getDisplayMetrics().density)));
                android.graphics.Path pth = new android.graphics.Path(); pth.addRoundRect(new android.graphics.RectF(0, 0, w, oh), new float[]{rad, rad, rad, rad, 0, 0, 0, 0}, android.graphics.Path.Direction.CW);
                cv.clipPath(pth);
                android.graphics.Rect src = new android.graphics.Rect(0, Math.max(0, (b.getHeight() - Math.round(oh * b.getWidth() / (float) w)) / 2), b.getWidth(), 0); src.bottom = Math.min(b.getHeight(), src.top + Math.round(oh * b.getWidth() / (float) w));
                cv.drawBitmap(b, src, new android.graphics.Rect(0, 0, w, oh), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                return out;
            } catch (Throwable t) { return null; }
        }

        @Override
        public RemoteViews getViewAt(int p) {
            if (p >= rows.size()) return null;
            Row r = rows.get(p);
            RemoteViews v;
            Intent fill = new Intent();
            if (r.tab != null) fill.putExtra("tab", r.tab);
            if (r.head && kind.equals("pano")) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_thead);
                v.setTextViewText(R.id.th_text, r.title);
                v.setTextViewTextSize(R.id.th_text, TypedValue.COMPLEX_UNIT_SP, 12.5f * sc);
                v.setTextColor(R.id.th_text, 0xFF8A8A8A);
                v.setOnClickFillInIntent(R.id.th_text, new Intent().putExtra("path", r.path).putExtra("tab", "pano").putExtra("direct", true));
            } else if (r.head && (kind.equals("today") || kind.equals("mandala"))) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_thead);
                v.setTextViewText(R.id.th_text, r.title);
                v.setTextViewTextSize(R.id.th_text, TypedValue.COMPLEX_UNIT_SP, 14 * sc);
                v.setTextColor(R.id.th_text, dark ? 0xFFEEEEEE : 0xFF202020);
                v.setOnClickFillInIntent(R.id.th_text, fill);
            } else if (r.head) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_head);
                v.setTextViewText(R.id.h_text, r.title);
                v.setTextViewTextSize(R.id.h_text, TypedValue.COMPLEX_UNIT_SP, 13 * sc);
                v.setOnClickFillInIntent(R.id.h_text, fill);
            } else if (kind.equals("pano") && "card".equals(r.big)) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_pcard);
                v.setTextViewText(R.id.pc_title, r.title);
                v.setViewVisibility(R.id.pc_title, r.title.isEmpty() ? View.GONE : View.VISIBLE);
                v.setTextViewText(R.id.pc_body, r.snip);
                v.setViewVisibility(R.id.pc_body, r.snip.isEmpty() ? View.GONE : View.VISIBLE);
                v.setViewVisibility(R.id.pc_pin, r.lvl == 1 ? View.VISIBLE : View.GONE);
                android.graphics.Bitmap bm = r.file == null ? null : cardImg(r.file);
                if (bm != null) { v.setImageViewBitmap(R.id.pc_img, bm); v.setViewVisibility(R.id.pc_img, View.VISIBLE); } else v.setViewVisibility(R.id.pc_img, View.GONE);
                v.setTextViewTextSize(R.id.pc_title, TypedValue.COMPLEX_UNIT_SP, 17 * sc);
                v.setTextViewTextSize(R.id.pc_body, TypedValue.COMPLEX_UNIT_SP, 14.5f * sc);
                int cc = 0xFFF1F3F4; try { if (r.col != null) cc = Color.parseColor(r.col); } catch (Exception e) { }
                v.setInt(R.id.pc_bg, "setColorFilter", cc);
                v.setOnClickFillInIntent(R.id.pc_root, new Intent().putExtra("path", r.path).putExtra("tab", "pano").putExtra("direct", true));
            } else if (kind.equals("pano") && "note".equals(r.big)) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_pnote);
                v.setTextViewText(R.id.pn_title, r.title);
                v.setViewVisibility(R.id.pn_title, r.title.isEmpty() ? View.GONE : View.VISIBLE);
                v.setTextViewText(R.id.pn_body, r.snip);
                v.setViewVisibility(R.id.pn_body, r.snip.isEmpty() ? View.GONE : View.VISIBLE);
                v.setTextViewTextSize(R.id.pn_title, TypedValue.COMPLEX_UNIT_SP, 16 * sc);
                v.setTextViewTextSize(R.id.pn_body, TypedValue.COMPLEX_UNIT_SP, 14 * sc);
                int col = 0xFFB8B8B8; try { if (r.col != null) col = Color.parseColor(r.col); } catch (Exception e) { }
                v.setInt(R.id.pn_strip, "setBackgroundColor", col);
                v.setViewVisibility(R.id.pn_strip, r.col == null ? View.GONE : View.VISIBLE);
                v.setInt(R.id.pn_root, "setBackgroundResource", c.getSharedPreferences("n", Context.MODE_PRIVATE).getBoolean("pw_ln_" + wid, false) ? R.drawable.w_line : 0);
                v.setOnClickFillInIntent(R.id.pn_root, new Intent().putExtra("path", r.path).putExtra("tab", "pano").putExtra("direct", true));
            } else if (kind.equals("pano")) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_task);
                boolean pd = r.pri == 0;
                SpannableString ps = new SpannableString(r.title == null ? "" : r.title);
                if (pd) ps.setSpan(new android.text.style.StrikethroughSpan(), 0, ps.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                v.setTextViewText(R.id.k_text, ps);
                v.setImageViewResource(R.id.k_chk, pd ? R.drawable.chk_done : R.drawable.chk_p4);
                v.setViewVisibility(R.id.k_sub, View.GONE);
                v.setTextViewText(R.id.k_proj, r.big == null ? "" : r.big);
                v.setTextViewTextSize(R.id.k_text, TypedValue.COMPLEX_UNIT_SP, 15 * sc);
                v.setTextColor(R.id.k_text, pd ? 0xFF9A9A9A : 0xFF202020);
                float pdd = c.getResources().getDisplayMetrics().density;
                v.setViewPadding(R.id.k_body, 0, Math.round(8 * pdd), 0, Math.round(8 * pdd));
                v.setViewPadding(R.id.k_chk, Math.round((16 + 26 * Math.min(r.lvl, 4)) * pdd), Math.round(10 * pdd), Math.round(14 * pdd), Math.round(10 * pdd));
                v.setTextColor(R.id.k_proj, 0xFF707070);
                v.setInt(R.id.k_root, "setBackgroundResource", c.getSharedPreferences("n", Context.MODE_PRIVATE).getBoolean("pw_ln_" + wid, false) ? R.drawable.w_line : 0);
                v.setOnClickFillInIntent(R.id.k_chk, new Intent().putExtra("op", "ptick").putExtra("path", r.path).putExtra("tid", r.tid));
                if (r.ckey != null) { v.setViewPadding(R.id.k_proj, Math.round(14 * pdd), Math.round(6 * pdd), Math.round(14 * pdd), Math.round(6 * pdd)); v.setTextViewTextSize(R.id.k_proj, TypedValue.COMPLEX_UNIT_SP, 15 * sc); }
                if (r.ckey != null) v.setOnClickFillInIntent(R.id.k_proj, new Intent().putExtra("op", "pcol").putExtra("key", r.ckey));
                v.setOnClickFillInIntent(R.id.k_body, new Intent().putExtra("path", r.path).putExtra("tab", "pano").putExtra("direct", true));
            } else if (kind.equals("mandala") || kind.equals("kalan")) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_task);
                boolean dn = r.pri == 0;
                SpannableString ms = new SpannableString(r.title == null ? "" : r.title);
                if (dn) ms.setSpan(new android.text.style.StrikethroughSpan(), 0, ms.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                v.setTextViewText(R.id.k_text, ms);
                v.setImageViewResource(R.id.k_chk, dn ? R.drawable.chk_done : R.drawable.chk_p4);
                v.setViewVisibility(R.id.k_sub, View.GONE);
                v.setTextViewText(R.id.k_proj, r.big == null ? "" : r.big);
                v.setTextViewTextSize(R.id.k_text, TypedValue.COMPLEX_UNIT_SP, 15 * sc);
                v.setTextColor(R.id.k_text, dn ? 0xFF9A9A9A : 0xFF202020);
                float dd = c.getResources().getDisplayMetrics().density;
                v.setViewPadding(R.id.k_body, 0, Math.round(8 * dd), 0, Math.round(8 * dd));
                v.setViewPadding(R.id.k_chk, Math.round(16 * dd), Math.round(12 * dd), Math.round(14 * dd), Math.round(12 * dd));
                Intent tk = new Intent().putExtra("op", "mtick").putExtra("tid", r.tid);
                v.setOnClickFillInIntent(R.id.k_chk, tk);
                v.setOnClickFillInIntent(R.id.k_body, tk);
            } else if (kind.equals("today")) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_task);
                v.setTextViewText(R.id.k_text, r.title);
                v.setImageViewResource(R.id.k_chk, r.pri == 1 ? R.drawable.chk_p1 : r.pri == 2 ? R.drawable.chk_p2 : r.pri == 3 ? R.drawable.chk_p3 : R.drawable.chk_p4);
                v.setTextViewText(R.id.k_sub, r.snip == null ? "" : r.snip);
                v.setViewVisibility(R.id.k_sub, r.snip == null || r.snip.isEmpty() ? View.GONE : View.VISIBLE);
                v.setTextColor(R.id.k_sub, Color.parseColor(r.col != null ? r.col : "#808080"));
                v.setTextViewText(R.id.k_proj, r.big == null ? "" : r.big);
                v.setTextViewTextSize(R.id.k_text, TypedValue.COMPLEX_UNIT_SP, 15 * sc);
                v.setTextColor(R.id.k_text, dark ? 0xFFEEEEEE : 0xFF202020);
                v.setTextColor(R.id.k_proj, dark ? 0xFFA0A0A0 : 0xFF808080);
                int px = Math.round((compact ? 3 : 10) * c.getResources().getDisplayMetrics().density);
                v.setViewPadding(R.id.k_body, 0, px, 0, px);
                int cp = Math.round((compact ? 12 : 16) * c.getResources().getDisplayMetrics().density), hp = Math.round(16 * c.getResources().getDisplayMetrics().density), vp = Math.round((compact ? 10 : 16) * c.getResources().getDisplayMetrics().density);
                v.setViewPadding(R.id.k_chk, hp, vp, Math.round(14 * c.getResources().getDisplayMetrics().density), vp);
                v.setTextViewTextSize(R.id.k_sub, TypedValue.COMPLEX_UNIT_SP, 13 * sc);
                v.setTextViewTextSize(R.id.k_proj, TypedValue.COMPLEX_UNIT_SP, 13 * sc);
                if (r.sub) {
                    float dn = c.getResources().getDisplayMetrics().density;
                    v.setTextViewTextSize(R.id.k_text, TypedValue.COMPLEX_UNIT_SP, 13.5f * sc);
                    v.setViewPadding(R.id.k_chk, Math.round((16 + 20 * r.depth) * dn), Math.round((compact ? 6 : 9) * dn), Math.round(12 * dn), Math.round((compact ? 6 : 9) * dn));
                    v.setViewPadding(R.id.k_body, 0, Math.round((compact ? 2 : 5) * dn), 0, Math.round((compact ? 2 : 5) * dn));
                    v.setTextViewText(R.id.k_proj, "");
                }
                if ("__perm".equals(r.tid)) { fill.putExtra("op", "perm"); v.setInt(R.id.k_sub, "setMaxLines", 4); }
                if ("__stat".equals(r.tid)) { v.setViewVisibility(R.id.k_chk, View.INVISIBLE); v.setInt(R.id.k_sub, "setMaxLines", 3); v.setTextColor(R.id.k_sub, dark ? 0xFF9D968F : 0xFF8A8A8A); v.setTextViewTextSize(R.id.k_sub, TypedValue.COMPLEX_UNIT_SP, 11.5f * sc); if (r.title.isEmpty()) v.setViewVisibility(R.id.k_text, View.GONE); }
                else { v.setViewVisibility(R.id.k_chk, View.VISIBLE); v.setViewVisibility(R.id.k_text, View.VISIBLE); }
                if (r.path != null) fill.putExtra("path", r.path).putExtra("direct", true);
                if (r.file != null && r.line != null) fill.putExtra("op", "tsheet").putExtra("file", r.file).putExtra("line", r.line);
                v.setOnClickFillInIntent(R.id.k_body, fill);
                Intent tk = new Intent().putExtra("op", "tick").putExtra("file", r.file).putExtra("tid", r.tid).putExtra("line", r.line);
                v.setOnClickFillInIntent(R.id.k_chk, tk);
            } else if (kind.equals("counters")) {
                v = new RemoteViews(c.getPackageName(), R.layout.w_counter);
                v.setTextViewText(R.id.n_big, r.big);
                v.setTextViewText(R.id.n_title, r.title);
                v.setTextViewText(R.id.n_sub, r.snip);
                v.setTextViewText(R.id.n_ymd, r.ymd); v.setViewVisibility(R.id.n_ymd, r.ymd.isEmpty() ? View.GONE : View.VISIBLE);
                v.setTextViewTextSize(R.id.n_ymd, TypedValue.COMPLEX_UNIT_SP, 12 * sc);
                v.setTextViewTextSize(R.id.n_big, TypedValue.COMPLEX_UNIT_SP, 15 * sc);
                v.setTextViewTextSize(R.id.n_title, TypedValue.COMPLEX_UNIT_SP, 14 * sc);
                v.setTextViewTextSize(R.id.n_sub, TypedValue.COMPLEX_UNIT_SP, 12 * sc);
                if (r.path != null) fill.putExtra("path", r.path).putExtra("direct", true);
                v.setOnClickFillInIntent(R.id.n_root, fill);
            } else {
                v = new RemoteViews(c.getPackageName(), R.layout.w_item);
                v.setTextViewText(R.id.i_title, hl(r.title, q));
                v.setTextViewText(R.id.i_snip, hl(r.snip, q));
                v.setTextViewTextSize(R.id.i_title, TypedValue.COMPLEX_UNIT_SP, 14 * sc);
                v.setTextViewTextSize(R.id.i_snip, TypedValue.COMPLEX_UNIT_SP, 12.5f * sc);
                if (r.path != null) fill.putExtra("path", r.path).putExtra("q", q);
                Intent fr = new Intent(fill).putExtra("direct", true);
                v.setOnClickFillInIntent(R.id.i_left, fill);
                v.setOnClickFillInIntent(R.id.i_right, fr);
            }
            return v;
        }
    }
}
