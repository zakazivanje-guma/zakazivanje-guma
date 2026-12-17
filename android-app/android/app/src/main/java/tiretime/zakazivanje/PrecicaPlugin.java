package tiretime.zakazivanje;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/* Prečica „Kasa“ na početnom ekranu (Zoran 17.12.). Zvanično: developer.android.com „Create shortcuts“ —
   requestPinShortcut (Android 8+), korisnik potvrđuje u prozoru telefona. Ista prečica (id „kasa“) postoji i kao stalna
   (res/xml/shortcuts.xml, dug pritisak na ikonicu). Dodir otvara aplikaciju sa adresom …?kasa=1 (App: getLaunchUrl /
   appUrlOpen), stranica tada otvori Kasu.
   Xiaomi bez dozvole „Prečice na početnom ekranu“ tiho odbije, a requestPinShortcut ipak vrati true (Arhiva v197) —
   zato prikvacena() proverava getPinnedShortcuts, a dozvole() otvara stranicu aplikacije u podešavanjima telefona. */
@CapacitorPlugin(name = "Precica")
public class PrecicaPlugin extends Plugin {
    static final String ID = "kasa";
    static final String ADRESA = "https://zakazivanje-guma.github.io/zakazivanje-guma/?kasa=1";

    @PluginMethod
    public void podrzano(PluginCall call) {
        JSObject r = new JSObject();
        r.put("podrzano", ShortcutManagerCompat.isRequestPinShortcutSupported(getContext()));
        r.put("proizvodjac", Build.MANUFACTURER);
        call.resolve(r);
    }

    @PluginMethod
    public void zakaci(PluginCall call) {
        Context c = getContext();
        JSObject r = new JSObject();
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(c)) { r.put("podrzano", false); call.resolve(r); return; }
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(ADRESA));
        i.setClass(c, MainActivity.class);
        ShortcutInfoCompat s = new ShortcutInfoCompat.Builder(c, ID)
            .setShortLabel("Kasa")
            .setLongLabel("Kasa")
            .setIcon(IconCompat.createWithResource(c, R.drawable.precica_kasa))
            .setIntent(i)
            .build();
        try {
            r.put("podrzano", true);
            r.put("poslato", ShortcutManagerCompat.requestPinShortcut(c, s, null));
            call.resolve(r);
        } catch (Exception e) {
            call.reject("PRECICA: " + e.getMessage());
        }
    }

    @PluginMethod
    public void prikvacena(PluginCall call) {
        JSObject r = new JSObject();
        if (Build.VERSION.SDK_INT < 26) { r.put("proveriva", false); call.resolve(r); return; }
        boolean ima = false;
        try {
            ShortcutManager sm = getContext().getSystemService(ShortcutManager.class);
            if (sm != null) for (ShortcutInfo s : sm.getPinnedShortcuts()) if (ID.equals(s.getId())) { ima = true; break; }
        } catch (Exception e) { r.put("proveriva", false); call.resolve(r); return; }
        r.put("proveriva", true);
        r.put("ima", ima);
        call.resolve(r);
    }

    @PluginMethod
    public void dozvole(PluginCall call) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getContext().getPackageName(), null));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getActivity().startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject("DOZVOLE: " + e.getMessage());
        }
    }

    /* v111: MainActivity javlja da je korisnik sam otišao iz aplikacije (stranica: brzi ulaz u Kasu se zatvara) */
    void korisnikOtisao() { notifyListeners("otisao", new JSObject()); }
}
