package tiretime.zakazivanje;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import org.json.JSONArray;
import org.json.JSONObject;

/* v114 (Zoran 17.12., korak B „Ko zove“): spisak klijenata po broju telefona i obaveštenje pri dolaznom pozivu.
   Spisak pravi stranica (cap/zg-native.js, ključ = normalizovan broj) i upisuje ga ovde (SharedPreferences), jer prijemnik
   poziva radi i kad je aplikacija zatvorena. */
final class Klijenti {
    static final String PREFS = "zg_poziv", SPISAK = "spisak", UKLJ = "ukljuceno", KANAL = "poziv";
    static final int OBAV_ID = 4711;

    /* isto kao zgKljuc u zg-native.js: samo cifre, bez 00 i 381 na početku, bez vodeće nule */
    static String kljuc(String broj) {
        if (broj == null) return "";
        String d = broj.replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("381")) d = d.substring(3);
        while (d.startsWith("0")) d = d.substring(1);
        return d;
    }

    /* v119 PRIVREMENO (Zoran 26.12.: posle v118 ništa se ne pojavljuje): dnevnik svakog koraka, poslednjih 20 — vidi se u
       Podešavanjima → 🧪 Ko zove — provera. Ukloniti kad se uzrok nađe. */
    static void zapis(Context c, String t) {
        try {
            SharedPreferences sp = sp(c);
            JSONArray a = new JSONArray(sp.getString("dnevnik", "[]"));
            JSONArray b = new JSONArray();
            b.put(new java.text.SimpleDateFormat("dd.MM. HH:mm:ss", java.util.Locale.US).format(new java.util.Date()) + "  " + t);
            for (int i = 0; i < a.length() && b.length() < 40; i++) b.put(a.getString(i));
            sp.edit().putString("dnevnik", b.toString()).apply();
        } catch (Exception e) { }
    }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static void kanal(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(KANAL) != null) return;
        NotificationChannel ch = new NotificationChannel(KANAL, "Ko zove", NotificationManager.IMPORTANCE_HIGH);   // HIGH = vidi se na vrhu ekrana
        ch.setDescription("Ime klijenta, auto, termin i hotel kad zove poznat broj");
        ch.setSound(null, null);   // telefon već zvoni
        nm.createNotificationChannel(ch);
    }

    /* v120 PRIVREMENO: da li telefon zaista drži naše obaveštenje (NotificationManager.getActiveNotifications) i koliko je kanal važan */
    static String stanjeObav(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            boolean ima = false;
            for (android.service.notification.StatusBarNotification s : nm.getActiveNotifications()) if (s.getId() == OBAV_ID) ima = true;
            String v = "?";
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(KANAL) != null) v = "" + nm.getNotificationChannel(KANAL).getImportance();
            boolean zak = ((android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE)).isKeyguardLocked();
            return "obaveštenje " + (ima ? "POSTOJI" : "NE POSTOJI") + ", važnost " + v + (zak ? ", zaključan" : ", otključan");
        } catch (Throwable e) { return "GREŠKA " + e; }
    }

    static void pozvao(Context c, String broj) {
        SharedPreferences sp = sp(c);
        if (!sp.getBoolean(UKLJ, false)) { zapis(c, "Ko zove je isključeno"); return; }
        String k = kljuc(broj);
        if (k.length() < 6) { zapis(c, "kratak broj"); return; }
        try {
            JSONObject sve = new JSONObject(sp.getString(SPISAK, "{}"));
            JSONObject o = sve.optJSONObject(k);
            if (o == null) { zapis(c, "nepoznat broj (…" + (k.length() > 3 ? k.substring(k.length() - 3) : k) + ", spisak " + sve.length() + ")"); return; }   // nepoznat broj → ništa
            kanal(c);
            JSONArray l = o.optJSONArray("l");
            StringBuilder tekst = new StringBuilder();
            if (l != null) for (int i = 0; i < l.length(); i++) { if (tekst.length() > 0) tekst.append('\n'); tekst.append(l.optString(i)); }
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(PrecicaPlugin.ADRESA.replace("?kasa=1", "?poziv=" + Uri.encode(o.optString("o")))));
            i.setClass(c, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            String prvi = l != null && l.length() > 0 ? l.optString(0) : "";
            NotificationCompat.Builder b = new NotificationCompat.Builder(c, KANAL)
                .setSmallIcon(R.drawable.ic_stat_poziv)
                .setContentTitle("📞 " + o.optString("n"))
                .setContentText(prvi)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(tekst.toString()))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setAutoCancel(true)
                .setContentIntent(pi);
            zapis(c, "poznat: " + o.optString("n"));
            zapis(c, "obaveštenja dozvoljena: " + NotificationManagerCompat.from(c).areNotificationsEnabled());
            NotificationManagerCompat.from(c).notify(OBAV_ID, b.build());
            zapis(c, "obaveštenje poslato");
            final Context a = c.getApplicationContext();
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> zapis(a, "posle 2 s: " + stanjeObav(a)), 2000);   /* v120 privremeno */
        } catch (SecurityException e) {
            zapis(c, "obaveštenje: nema dozvole");
        } catch (Throwable e) {
            zapis(c, "GREŠKA: " + e);
        }
        /* v119: kartica posle obaveštenja i odvojeno — jedno ne sme da spreči drugo */
        try {
            JSONObject o = new JSONObject(sp.getString(SPISAK, "{}")).optJSONObject(k);
            if (o != null) zapis(c, "kartica: " + KarticaPoziva.pokazi(c, o));
        } catch (Throwable e) { zapis(c, "kartica GREŠKA: " + e); }
    }
}
