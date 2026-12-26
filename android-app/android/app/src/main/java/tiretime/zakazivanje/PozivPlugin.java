package tiretime.zakazivanje;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

/* v114 korak B „Ko zove“ — uključivanje (dozvole), spisak klijenata, isključivanje. */
@CapacitorPlugin(name = "Poziv", permissions = {
    @Permission(alias = "poziv", strings = { Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG }),
    @Permission(alias = "obavestenja", strings = { "android.permission.POST_NOTIFICATIONS" })
})
public class PozivPlugin extends Plugin {
    private boolean imaDozvole() {
        boolean p = getPermissionState("poziv") == PermissionState.GRANTED;
        boolean o = Build.VERSION.SDK_INT < 33 || getPermissionState("obavestenja") == PermissionState.GRANTED;
        return p && o;
    }

    private JSObject stanjeObj() {
        JSObject r = new JSObject();
        r.put("ukljuceno", Klijenti.sp(getContext()).getBoolean(Klijenti.UKLJ, false) && imaDozvole());
        r.put("dozvole", imaDozvole());
        r.put("proizvodjac", Build.MANUFACTURER);
        r.put("kartica", KarticaPoziva.dozvoljeno(getContext()));   /* v118: „Prikaz preko drugih aplikacija“ */
        return r;
    }

    @PluginMethod
    public void stanje(PluginCall call) { call.resolve(stanjeObj()); }

    @PluginMethod
    public void ukljuci(PluginCall call) {
        if (imaDozvole()) { posleDozvola(call); return; }
        String[] a = Build.VERSION.SDK_INT >= 33 ? new String[] { "poziv", "obavestenja" } : new String[] { "poziv" };
        requestPermissionForAliases(a, call, "posleDozvola");
    }

    @PermissionCallback
    private void posleDozvola(PluginCall call) {
        boolean ok = imaDozvole();
        Klijenti.sp(getContext()).edit().putBoolean(Klijenti.UKLJ, ok).apply();
        if (ok) Klijenti.kanal(getContext());
        call.resolve(stanjeObj());
    }

    @PluginMethod
    public void iskljuci(PluginCall call) {
        Klijenti.sp(getContext()).edit().putBoolean(Klijenti.UKLJ, false).apply();
        call.resolve(stanjeObj());
    }

    @PluginMethod
    public void spisak(PluginCall call) {
        JSObject m = call.getObject("mapa", new JSObject());
        Klijenti.sp(getContext()).edit().putString(Klijenti.SPISAK, m.toString()).apply();
        call.resolve();
    }

    /* v118: ekran „Prikaz preko drugih aplikacija“ za Zakazivanje (Settings.ACTION_MANAGE_OVERLAY_PERMISSION) */
    @PluginMethod
    public void dozvolaKartica(PluginCall call) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getActivity().startActivity(i);
            call.resolve();
        } catch (Exception e) { call.reject("KARTICA: " + e.getMessage()); }
    }

    /* v119 privremeno: dnevnik koraka „Ko zove“ */
    @PluginMethod
    public void dnevnik(PluginCall call) {
        JSObject r = new JSObject();
        r.put("dnevnik", Klijenti.sp(getContext()).getString("dnevnik", "[]"));
        r.put("kartica", KarticaPoziva.dozvoljeno(getContext()));
        r.put("obavestenja", androidx.core.app.NotificationManagerCompat.from(getContext()).areNotificationsEnabled());
        r.put("telefon", getPermissionState("poziv") == PermissionState.GRANTED);
        r.put("ukljuceno", Klijenti.sp(getContext()).getBoolean(Klijenti.UKLJ, false));
        try { r.put("spisak", new org.json.JSONObject(Klijenti.sp(getContext()).getString(Klijenti.SPISAK, "{}")).length()); } catch (Exception e) { r.put("spisak", -1); }
        call.resolve(r);
    }

    @PluginMethod
    public void probaj(PluginCall call) {   /* „Probaj“: isto obaveštenje kao za pravi poziv, za dati broj */
        final String broj = call.getString("broj", "");
        getBridge().executeOnMainThread(() -> {   /* prozor kartice samo sa glavne niti */
            Klijenti.zapis(getContext(), "PROBA iz aplikacije");
            Klijenti.pozvao(getContext(), broj);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> KarticaPoziva.skloni(getContext()), 15000);   /* nema kraja poziva → skloni posle 15 s */
        });
        call.resolve();
    }
}
