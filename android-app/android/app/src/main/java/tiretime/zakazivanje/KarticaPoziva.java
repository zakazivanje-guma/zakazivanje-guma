package tiretime.zakazivanje;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/* v118 (Zoran 26.12.): KARTICA PREKO POZIVA — obaveštenje se pokaže nakratko pa ga ekran poziva prekrije; kartica ostaje od
   zvona do kraja poziva (IDLE je skida) ili do ✕. Prozor TYPE_APPLICATION_OVERLAY uz dozvolu SYSTEM_ALERT_WINDOW
   („Prikaz preko drugih aplikacija“, Settings.ACTION_MANAGE_OVERLAY_PERMISSION; provera Settings.canDrawOverlays —
   developer.android.com Manifest.permission). Izgled: krem kartica kao u odobrenoj slici. */
final class KarticaPoziva {
    private static View pogled;

    static boolean dozvoljeno(Context c) { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c); }

    private static int dp(Context c, float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()); }

    private static TextView tekst(Context c, String s, float sp, int boja, boolean jako) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(boja);
        if (jako) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static void pokazi(Context c0, JSONObject o) {
        Context c = c0.getApplicationContext();
        if (!dozvoljeno(c)) return;
        skloni(c);
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            FrameLayout okvir = new FrameLayout(c);
            LinearLayout k = new LinearLayout(c);
            k.setOrientation(LinearLayout.VERTICAL);
            int p = dp(c, 16);
            k.setPadding(p, dp(c, 12), p, dp(c, 14));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#F7F2E6"));
            bg.setCornerRadius(dp(c, 20));
            bg.setStroke(dp(c, 2), Color.parseColor("#2F4A3C"));
            k.setBackground(bg);
            /* v120: bez senke — prozor je iste veličine kao kartica pa je sekao senku (sivi uglovi) */
            k.addView(tekst(c, "Zakazivanje · ko zove", 12.5f, Color.parseColor("#6B6450"), false));
            TextView ime = tekst(c, o.optString("n"), 21, Color.parseColor("#1F3A2E"), true);
            ime.setPadding(0, dp(c, 6), dp(c, 40), dp(c, 2));
            k.addView(ime);
            JSONArray l = o.optJSONArray("l");
            if (l != null) for (int i = 0; i < l.length(); i++) {
                TextView r = tekst(c, l.optString(i), 16, Color.parseColor("#333333"), false);
                r.setPadding(0, dp(c, 2), 0, 0);
                k.addView(r);
            }
            TextView znak = tekst(c, "✓ Postojeći klijent", 13, Color.WHITE, true);
            GradientDrawable zb = new GradientDrawable();
            zb.setColor(Color.parseColor("#2F4A3C"));
            zb.setCornerRadius(dp(c, 999));
            znak.setBackground(zb);
            znak.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
            LinearLayout.LayoutParams zp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            zp.topMargin = dp(c, 10);
            /* v122 (Zoran 27.12. „to je to“): dodir bilo gde na karticu (osim ✕) otvara klijenta u aplikaciji, razgovor traje dalje */
            LinearLayout dno = new LinearLayout(c);
            dno.setOrientation(LinearLayout.HORIZONTAL);
            dno.setGravity(Gravity.CENTER_VERTICAL);
            dno.addView(znak, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            TextView ot = tekst(c, "Otvori karticu ›", 15, Color.parseColor("#2F4A3C"), true);
            ot.setGravity(Gravity.END);
            dno.addView(ot, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            k.addView(dno, zp);
            final String sta = o.optString("o");
            k.setOnClickListener(v -> otvori(c, sta));
            okvir.addView(k, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            TextView x = tekst(c, "✕", 18, Color.parseColor("#4A4A4A"), false);
            x.setGravity(Gravity.CENTER);
            GradientDrawable xb = new GradientDrawable();
            xb.setShape(GradientDrawable.OVAL);
            xb.setColor(Color.parseColor("#E7DFCC"));
            x.setBackground(xb);
            FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(dp(c, 40), dp(c, 40), Gravity.TOP | Gravity.END);
            xp.setMargins(0, dp(c, 8), dp(c, 8), 0);
            x.setElevation(dp(c, 12));
            x.setOnClickListener(v -> skloni(c));
            okvir.addView(x, xp);
            int tip = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, tip,
                /* v120 (Zoran 26.12.: na zaključanom se ne vidi): FLAG_SHOW_WHEN_LOCKED — bez nje sistem krije prozor dok je telefon
                   zaključan i kad je ekran poziva preko zaključanog (AOSP DisplayPolicy.shouldBeHiddenByKeyguard, WindowState.canShowWhenLocked).
                   Zastarela je za Activity; za prozor bez Activity-ja jedina postoji. */
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP;
            lp.y = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.22f);   /* ispod broja na ekranu poziva, iznad dugmadi */
            int m = dp(c, 14);
            okvir.setPadding(m, 0, m, 0);
            wm.addView(okvir, lp);
            pogled = okvir;
        } catch (Throwable e) { pogled = null; }
    }

    /* Otključan → odmah aplikacija (pokretanje iz pozadine je dozvoljeno uz SYSTEM_ALERT_WINDOW — developer.android.com
       „background-starts“). Zaključan → OtkljucajActivity traži otključavanje, pa otvara; podaci klijenata se bez toga ne prikazuju. */
    private static void otvori(Context c, String sta) {
        try {
            KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && km != null && km.isKeyguardLocked()) {
                Intent i = new Intent(c, OtkljucajActivity.class);
                i.putExtra("sta", sta);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                c.startActivity(i);   /* kartica ostaje dok se telefon ne otključa */
                return;
            }
            c.startActivity(Klijenti.namera(c, sta));
            skloni(c);
        } catch (Throwable e) {
            android.widget.Toast.makeText(c, "Kartica se nije otvorila: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    static void skloni(Context c0) {
        View v = pogled; pogled = null;
        if (v == null) return;
        try { ((WindowManager) c0.getApplicationContext().getSystemService(Context.WINDOW_SERVICE)).removeView(v); } catch (Exception e) { }
    }
}
