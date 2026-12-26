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

    /* otvara klijenta u aplikaciji (…?poziv=t:ID | h:ID | q:ime → zg-native.js otvoriKlijenta); isto za obaveštenje i karticu poziva */
    static Intent namera(Context c, String sta) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(PrecicaPlugin.ADRESA.replace("?kasa=1", "?poziv=" + Uri.encode(sta))));
        i.setClass(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    static void pozvao(Context c, String broj) {
        SharedPreferences sp = sp(c);
        if (!sp.getBoolean(UKLJ, false)) return;
        String k = kljuc(broj);
        if (k.length() < 6) return;
        try {
            JSONObject sve = new JSONObject(sp.getString(SPISAK, "{}"));
            JSONObject o = sve.optJSONObject(k);
            if (o == null) return;   // nepoznat broj → ništa
            kanal(c);
            JSONArray l = o.optJSONArray("l");
            StringBuilder tekst = new StringBuilder();
            if (l != null) for (int i = 0; i < l.length(); i++) { if (tekst.length() > 0) tekst.append('\n'); tekst.append(l.optString(i)); }
            PendingIntent pi = PendingIntent.getActivity(c, 1, namera(c, o.optString("o")), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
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
            NotificationManagerCompat.from(c).notify(OBAV_ID, b.build());
        } catch (SecurityException e) {
            /* nema dozvole za obaveštenja */
        } catch (Throwable e) {
            /* oštećen spisak → ništa */
        }
        /* v119: kartica posle obaveštenja i odvojeno — jedno ne sme da spreči drugo */
        try {
            JSONObject o = new JSONObject(sp.getString(SPISAK, "{}")).optJSONObject(k);
            if (o != null) KarticaPoziva.pokazi(c, o);
        } catch (Throwable e) { /* kartica ne sme da obori prijemnik */ }
    }
}
