package com.emre.notlarim;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Asistanın uygulama bilgisi (kısa kılavuz) ve onayla çalışan iki yetkisi: görev ekle, nota satır ekle. */
class AiAct {
    /** Telefondaki model de okuyabilsin diye kısa tutulur (toplam alanı 2048 birim). */
    static final String GUIDE = "UYGULAMA KILAVUZU:\n"
            + "- Notlar başlıklıdır; bir notu etiketi özel yapar. #görev: görevler. #kart: her satır \"soru :: cevap\". "
            + "#doğumgünü, #yıldönümü, #gerisayım: \"ad :: gün.ay.yıl\" sayaçları. #tahta: kartlı, oklu beyaz tahta. #tema: haftanın teması. #journal: günlük. #sağlık: spor ve kalori.\n"
            + "- Görev yazımı: \"iş, yarın 14:00, p1, her hafta\". p1 en önemli, p4 en az. Yeni görevler \"Gelen kutusu\" notuna gider.\n"
            + "- Hızlı eklemede \"@Başlık metin\" yazınca metin o notun altına eklenir.\n";

    static final String CMD = "EKLEME YETKİN: Emre bir şey eklemeni, kaydetmeni ya da hatırlatmanı isterse cevabının sonuna, her biri ayrı satırda şu komutları yaz. Emre onaylayınca eklenir, o yüzden \"ekledim\" deme.\n"
            + "+GÖREV: iş, zaman, öncelik\n+EKLE: Not başlığı | eklenecek satır\n"
            + "Örnek: \"yarın 10'da dişçi\" → +GÖREV: dişçi, yarın 10:00\nÖrnek: \"alışverişe süt yaz\" → +EKLE: Alışveriş | süt\nÖrnek: \"Fransa'nın başkenti Paris, kart yap\" → +EKLE: Başkentler | Fransa :: Paris\n"
            + "Zamanı Emre'nin söylediği gibi yaz, tarihi kendin hesaplama. Sadece soru sorduysa komut yazma. Silme ya da var olan yazıyı değiştirme istenirse bunu uygulamadaki asistandan (sağ üstteki ↗) yapabileceğini söyle.\n";

    static class Cmd { boolean task, fresh, on = true; String title = "", text = ""; }

    static final Pattern P = Pattern.compile("(?m)^[ \\t]*(?:[-*>•][ \\t]+)?[`*]*(?:\\+[ \\t]*(?iu:(görev|gorev|ekle))|(GÖREV|EKLE))[ \\t]*[:：][`*]*[ \\t]*(.+?)[`*]*[ \\t]*$");

    static List<Cmd> parse(String a) {
        List<Cmd> out = new ArrayList<>();
        Matcher m = P.matcher(a == null ? "" : a.replace("\r", ""));
        while (m.find() && out.size() < 20) {
            Cmd c = new Cmd(); String k = m.group(1) != null ? m.group(1) : m.group(2), v = m.group(3).trim();
            c.task = !k.toLowerCase(Store.TR).startsWith("ekle");
            if (c.task) c.text = v.replaceFirst("^- \\[ \\] ", "").replaceAll("\\s*[,|]\\s*", ", ").replaceAll("[,\\s]+$", "");
            else {
                int i = v.indexOf('|'); if (i <= 0) continue;
                c.title = v.substring(0, i).trim().replaceFirst("^@", "").replaceAll("^[\"“”'‘]+|[\"“”'’]+$", "").trim(); c.text = v.substring(i + 1).trim();
                if (c.title.isEmpty()) continue;
            }
            if (!c.text.isEmpty()) out.add(c);
        }
        return out;
    }
    static String strip(String a) {
        return P.matcher(a == null ? "" : a.replace("\r", "")).replaceAll("").replaceAll("(?m)^```\\w*\\s*$", "").replaceAll("\n{3,}", "\n\n").trim();
    }

    /** Modelin yazdığı görev: virgüller zaman okuyucuya engel olmasın */
    static Store.TP task(Context c, Cmd k) {
        Store.TP r = Store.parseTask(c, k.text.replace(",", " , "));
        r.title = r.title.replaceAll("(\\s*,)+\\s*$", "").replaceAll("^(\\s*,)+\\s*", "").replaceAll("\\s*,(\\s*,)*\\s*", ", ").trim();
        return r;
    }

    /** Başlığı var olan nota bağlar; yoksa fresh = yeni not açılacak. */
    static void resolve(Context c, List<Cmd> l) {
        for (Cmd k : l) {
            if (k.task) continue;
            if (Store.findPano(c, k.title) != null) { k.title = Store.findTitle(c, k.title); continue; }
            String[] b = Store.bestTitle(c, k.title);
            if (b != null) { k.title = b[0]; continue; }
            k.fresh = true;
        }
    }
    /** Yeni açılan nota, satırın biçimine göre etiket: "soru :: cevap" → #kart, "ad :: tarih" → sayaç */
    static String tag(Cmd k) {
        if (!k.text.contains("::") || k.text.contains("#")) return "";
        Matcher m = Pattern.compile("::\\s*\\d{1,2}[./]\\d{1,2}(?:[./](\\d{4}))?\\s*$").matcher(k.text);
        if (!m.find()) return "#kart";
        String t = (k.title + " " + k.text).toLowerCase(Store.TR);
        if (t.contains("doğum")) return "#doğumgünü";
        return m.group(1) != null && Integer.parseInt(m.group(1)) >= java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) ? "#gerisayım" : "#yıldönümü";
    }
    static String label(Context c, Cmd k) {
        if (k.task) {
            Store.TP r = task(c, k); String[] d = Store.dueLabel(r.date, r.time);
            return "☐ " + r.title + (d != null ? "\n     📅 " + d[0] : "") + (r.rec != null ? "\n     ↻ " + r.rec : "") + (r.pri < 4 ? "\n     ⚑ P" + r.pri : "") + "\n     → Görevler";
        }
        return "＋ " + k.text + "\n     → " + (k.fresh ? "yeni not: “" + k.title + "”" + (tag(k).isEmpty() ? "" : " " + tag(k)) : "“" + k.title + "” notu");
    }

    /** Uygular; hata varsa açıklaması, yoksa null döner. */
    static String run(Context c, Cmd k) {
        Store.lastErr = null;
        boolean ok;
        if (k.task) {
            Store.TP r = task(c, k);
            if (r.title.isEmpty()) return "Görevin adı boş";
            ok = Store.addTask(c, r.title + (r.date != null ? " " + r.date : "") + (r.time != null ? " " + r.time : "") + (r.rec != null ? " " + r.rec : "") + (r.pri < 4 ? " p" + r.pri : ""));
        } else {
            File f = Store.findPano(c, k.title);
            if (f == null)
                ok = Store.write(Store.unique(new File(Store.root(c), "Pano"), Store.safe(k.title)), "---\ntitle: " + k.title.replaceAll("[\\r\\n]", " ") + "\n---\n" + k.text + "\n" + (tag(k).isEmpty() ? "" : "\n" + tag(k) + "\n"));
            else if (Store.fmTitle(Store.read(f)) == null) ok = ShareActivity.appendTo(f, k.text, "", null);
            else ok = Store.addToTitled(c, k.title + " " + k.text);
        }
        return ok ? null : Store.lastErr != null ? Store.lastErr : "Kaydedilemedi";
    }
}
