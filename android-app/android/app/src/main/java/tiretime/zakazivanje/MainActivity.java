package tiretime.zakazivanje;

import android.content.Intent;
import android.content.IntentSender;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.ValueCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import android.webkit.WebView;
import androidx.webkit.ScriptHandler;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.PluginHandle;
import com.getcapacitor.WebViewListener;
import java.util.Collections;
import java.util.List;

/* Zakazivanje guma — Android omotač (Capacitor 8.5.2, uzor Arhiva). Stranica se učitava sa
   https://zakazivanje-guma.github.io/zakazivanje-guma/ (capacitor.config.json server.url), pa izmene stižu kao i u Chrome-u;
   nov APK samo kad se menja Android deo. Most ka telefonu: cap/zg-native.js u veb aplikaciji. */
public class MainActivity extends BridgeActivity {
    private ValueCallback<Uri[]> slikePovratak;
    private final ActivityResultLauncher<PickVisualMediaRequest> biracVise =
        registerForActivityResult(new ActivityResultContracts.PickMultipleVisualMedia(), (List<Uri> uris) ->
            vratiSlike(uris == null || uris.isEmpty() ? null : uris.toArray(new Uri[0])));
    private final ActivityResultLauncher<PickVisualMediaRequest> biracJedan =
        registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), (Uri uri) ->
            vratiSlike(uri == null ? null : new Uri[] { uri }));

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(SacuvajKaoPlugin.class);   // pre super.onCreate (zvanična dokumentacija Capacitor-a)
        registerPlugin(TrakePlugin.class);
        registerPlugin(SpoljnoPlugin.class);
        registerPlugin(PrecicaPlugin.class);
        registerPlugin(PozivPlugin.class);   // v114 korak B „Ko zove“
        registerPlugin(KalendarPlugin.class);   // v115 korak C kalendar telefona
        registerPlugin(KopijaPlugin.class);   // v127 kopija koja se pravi sama
        super.onCreate(savedInstanceState);
        // Galerija: Androidov birač fotografija (kao u Chrome-u) umesto opšteg birača fajlova
        getBridge().getWebView().setWebChromeClient(new BiracSlika(getBridge(), this));
        getBridge().getWebView().setOverScrollMode(View.OVER_SCROLL_NEVER);
        /* v111 (Zoran 17.12.: sve je bilo „malo uvećano“, Predato preko UKUPNO): slova kao u Chrome-u — WebView ne uvećava
           tekst po veličini slova telefona (WebSettings.setTextZoom, procenat; 100 = bez uvećanja). */
        getBridge().getWebView().getSettings().setTextZoom(100);
        /* v111 prečica Kasa sa zatvorene aplikacije: pre prvog iscrtavanja stranica se sakrije (zg-wait), pa se pokaže tek
           otvorena Kasa — bez bljeska početnog ekrana (uzor Arhiva sc-wait). Zvanično: WebViewCompat.addDocumentStartJavaScript. */
        if (jeKasa(getIntent()) && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                final ScriptHandler sh = WebViewCompat.addDocumentStartJavaScript(getBridge().getWebView(),
                    "document.documentElement.classList.add('zg-wait');window.ZG_KASA_START=true;",
                    Collections.singleton("https://zakazivanje-guma.github.io"));
                getBridge().addWebViewListener(new WebViewListener() {
                    @Override public void onPageLoaded(WebView w) { try { sh.remove(); } catch (Exception e) { } }
                });
            } catch (Exception e) { /* bez skripte: stranica sama otvori Kasu (malo kasnije) */ }
        }
        getWindow().getDecorView().post(() -> TrakePlugin.primeni(this));
    }

    static boolean jeKasa(Intent i) {
        return i != null && i.getData() != null && "1".equals(i.getData().getQueryParameter("kasa"));
    }

    /* v111 (uzor Arhiva v426): korisnik je SAM otišao iz aplikacije (dugme za početni ekran, nedavne aplikacije) —
       javlja se stranici (Kasa otvorena prečicom se tada zatvara zajedno sa aplikacijom). Zvanično Activity.onUserLeaveHint:
       ne poziva se za dolazni poziv ni gašenje ekrana. Isti poziv stiže i kad aplikacija sama pokrene drugu aktivnost
       (Sačuvaj kao, deljenje, izbor slika) — to se beleži i ne javlja. Javlja se tek u onStop. */
    private boolean samPokrenuo = false, korisnikOdlazi = false;

    @Override
    public void startActivityForResult(Intent intent, int requestCode, Bundle options) {
        samPokrenuo = true;
        super.startActivityForResult(intent, requestCode, options);
    }

    @Override
    public void startIntentSenderForResult(IntentSender intent, int requestCode, Intent fillInIntent,
                                           int flagsMask, int flagsValues, int extraFlags, Bundle options)
            throws IntentSender.SendIntentException {
        samPokrenuo = true;
        super.startIntentSenderForResult(intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options);
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (!samPokrenuo) korisnikOdlazi = true;
    }

    @Override
    public void onResume() {
        super.onResume();
        samPokrenuo = false;
        korisnikOdlazi = false;
    }

    @Override
    public void onStop() {
        super.onStop();
        if (korisnikOdlazi) {
            korisnikOdlazi = false;
            PluginHandle h = getBridge() == null ? null : getBridge().getPlugin("Precica");
            if (h != null) ((PrecicaPlugin) h.getInstance()).korisnikOtisao();
        }
    }

    void izaberiSlike(ValueCallback<Uri[]> povratak, boolean vise) {
        vratiSlike(null);
        slikePovratak = povratak;
        PickVisualMediaRequest zahtev = new PickVisualMediaRequest.Builder()
            .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
            .build();
        try {
            if (vise) biracVise.launch(zahtev); else biracJedan.launch(zahtev);
        } catch (Exception e) {
            vratiSlike(null);
        }
    }

    private void vratiSlike(Uri[] uris) {
        ValueCallback<Uri[]> p = slikePovratak;
        slikePovratak = null;
        if (p != null) p.onReceiveValue(uris);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        getWindow().getDecorView().post(() -> TrakePlugin.primeni(this));
    }
}
