package tiretime.zakazivanje;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.TelephonyManager;

/* v114 korak B: dolazni poziv (TelephonyManager.ACTION_PHONE_STATE_CHANGED — izuzet od ograničenja za prijemnike u manifestu,
   developer.android.com „Implicit broadcast exceptions“). Broj stiže samo uz READ_CALL_LOG i READ_PHONE_STATE (Android 9);
   obaveštenje se šalje u stanju RINGING (dolazi dva puta — bez broja i sa brojem; obaveštenje istog id-ja se samo zameni). */
public class PozivPrijemnik extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null || !TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(i.getAction())) return;
        String st = i.getStringExtra(TelephonyManager.EXTRA_STATE);
        @SuppressWarnings("deprecation") String b0 = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
        Klijenti.zapis(c, "poziv: " + st + (b0 == null || b0.isEmpty() ? " (bez broja)" : " (sa brojem)"));   /* v119 privremeno */
        if (TelephonyManager.EXTRA_STATE_IDLE.equals(st)) { if (b0 != null && !b0.isEmpty()) Klijenti.zapis(c, "kraj poziva: " + Klijenti.stanjeObav(c)); KarticaPoziva.skloni(c); return; }   /* v118: kraj poziva skida karticu */
        if (!TelephonyManager.EXTRA_STATE_RINGING.equals(st)) return;   /* OFFHOOK (razgovor): kartica ostaje */
        @SuppressWarnings("deprecation") String broj = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
        if (broj == null || broj.isEmpty()) return;
        Klijenti.pozvao(c, broj);
    }
}
