package tiretime.zakazivanje;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import androidx.browser.customtabs.CustomTabsIntent;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.net.URISyntaxException;

/* Ono što Chrome ume, a WebView ne:
   - adrese „intent:“ (📞 u terminu bez broja otvara spisak poziva Google Telefona, v61): Capacitor takve adrese predaje
     kao ACTION_VIEW, što za intent: ne radi → ovde Intent.parseUri(URI_INTENT_SCHEME), zvanični Android način.
     (tel: Capacitor sam predaje telefonu — Bridge.launchIntent, ACTION_VIEW; sms: → poruka(), v121.)
   - nalepi(): tekst iz privremene memorije (📋 u polju Telefon). Android 10+ dozvoljava čitanje samo aplikaciji u
     prvom planu — ovde jeste, korisnik upravo dodiruje dugme. Uzor: Arhiva SpoljnoPlugin. */
@CapacitorPlugin(name = "Spoljno")
public class SpoljnoPlugin extends Plugin {
    @Override
    public Boolean shouldOverrideLoad(Uri url) {
        if (url != null && "sms".equals(url.getScheme())) { poruka(url); return true; }
        if (url == null || !"intent".equals(url.getScheme())) return null;
        try {
            Intent i = Intent.parseUri(url.toString(), Intent.URI_INTENT_SCHEME);
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            i.setComponent(null);
            i.setSelector(null);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        } catch (URISyntaxException | ActivityNotFoundException | SecurityException e) {
            /* nema aplikacije (telefon bez Google Telefona) → ništa, kao u Chrome-u */
        }
        return true;
    }

    /* v121 (Zoran 26.12.: 💬 u terminu ne radi u APK-u): Capacitor šalje ACTION_VIEW sms:…?body=, a kad ne uspe, ćuti
       (Bridge.launchIntent guta ActivityNotFoundException). Zvanični način (developer.android.com „Common intents“):
       ACTION_SENDTO + smsto: + „sms_body“. Neuspeh se vidi na ekranu. */
    private void poruka(Uri url) {
        String deo = url.getEncodedSchemeSpecificPart(), broj = deo, tekst = "";
        int q = deo.indexOf('?');
        if (q >= 0) {
            broj = deo.substring(0, q);
            for (String p : deo.substring(q + 1).split("&")) if (p.startsWith("body=")) tekst = Uri.decode(p.substring(5));
        }
        try {
            Intent i = new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", Uri.decode(broj), null));
            i.putExtra("sms_body", tekst);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            android.widget.Toast.makeText(getContext(), "Poruke se nisu otvorile: na telefonu nema aplikacije za SMS.", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /* v116 (uzor Arhiva v416): stranica (Google AI Studio) u Custom Tab-u — sa prijavom iz Chrome-a; ✕ ili Nazad vraća
       pravo u aplikaciju. Bez pregledača sa Custom Tabs → obično otvaranje (ACTION_VIEW). */
    @PluginMethod
    public void otvori(PluginCall call) {
        String url = call.getString("url", "");
        if (!url.startsWith("https://")) { call.reject("url"); return; }
        try {
            new CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(getActivity(), Uri.parse(url));
            call.resolve();
            return;
        } catch (Exception e) { /* obično otvaranje */ }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (ActivityNotFoundException e) {
            call.reject("nema pregledaca");
        }
    }

    @PluginMethod
    public void nalepi(PluginCall call) {
        JSObject r = new JSObject();
        String tekst = "";
        try {
            ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData c = cm.getPrimaryClip();
                if (c != null && c.getItemCount() > 0) {
                    CharSequence s = c.getItemAt(0).coerceToText(getContext());
                    if (s != null) tekst = s.toString();
                }
            }
        } catch (Exception e) { /* prazno */ }
        r.put("tekst", tekst);
        call.resolve(r);
    }
}
