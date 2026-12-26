package tiretime.zakazivanje;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

/* v122: dodir na karticu poziva dok je telefon zaključan. Providan ekran preko brave (showWhenLocked) koji samo traži
   otključavanje (KeyguardManager.requestDismissKeyguard — traži vidljiv Activity) i posle toga otvara klijenta.
   Odustajanje ili greška → zatvara se, poziv i kartica ostaju. Ovde se ne prikazuje nijedan podatak. */
public class OtkljucajActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final String sta = getIntent().getStringExtra("sta");
        if (sta == null || Build.VERSION.SDK_INT < 26) { finish(); return; }
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        else getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null) { finish(); return; }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() {
                try { startActivity(Klijenti.namera(OtkljucajActivity.this, sta)); KarticaPoziva.skloni(OtkljucajActivity.this); } catch (Exception e) { }
                finish();
            }
            @Override public void onDismissCancelled() { finish(); }
            @Override public void onDismissError() { finish(); }
        });
    }
}
