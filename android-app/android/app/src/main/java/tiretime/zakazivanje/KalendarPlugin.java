package tiretime.zakazivanje;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.util.TimeZone;

/* v115 (Zoran 17.12., korak C): Google kalendar u Android aplikaciji = kalendar telefona (Calendar Provider,
   developer.android.com/identity/providers/calendar-provider): čitanje/upis traži READ_CALENDAR i WRITE_CALENDAR.
   Kalendar Google naloga sinhronizuje telefon sam (sync adapter). Podsetnik = Reminders (METHOD_ALERT) samog događaja.
   - kalendari(): dozvola (jednom), pa spisak kalendara u koje sme da se upisuje (CALENDAR_ACCESS_LEVEL >= CONTRIBUTOR)
   - upisi({kal, id?, naslov, opis, pocetak, kraj, min}): izmena postojećeg (id) ili nov; bez id-ja prvo traži isti naslov i
     početak u tom kalendaru (događaj iz Chrome verzije) — bez duplikata → {id}
   - obrisi({id}) */
@CapacitorPlugin(name = "Kalendar", permissions = {
    @Permission(alias = "kalendar", strings = { Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR })
})
public class KalendarPlugin extends Plugin {
    private boolean ima() { return getPermissionState("kalendar") == PermissionState.GRANTED; }

    @PluginMethod
    public void kalendari(PluginCall call) {
        if (!ima()) { requestPermissionForAlias("kalendar", call, "posleDozvole"); return; }
        posleDozvole(call);
    }

    @PermissionCallback
    private void posleDozvole(PluginCall call) {
        JSObject r = new JSObject();
        if (!ima()) { r.put("dozvola", false); call.resolve(r); return; }
        JSArray a = new JSArray();
        String[] kol = { CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.IS_PRIMARY };
        try (Cursor c = getContext().getContentResolver().query(CalendarContract.Calendars.CONTENT_URI, kol,
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + " >= ? AND " + CalendarContract.Calendars.VISIBLE + " = 1",
                new String[] { String.valueOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) }, null)) {
            while (c != null && c.moveToNext()) {
                JSObject o = new JSObject();
                o.put("id", String.valueOf(c.getLong(0)));
                o.put("ime", c.getString(1));
                o.put("nalog", c.getString(2));
                o.put("google", "com.google".equals(c.getString(3)));
                o.put("glavni", c.getInt(4) == 1);
                a.put(o);
            }
        } catch (Exception e) { call.reject("KALENDARI: " + e.getMessage()); return; }
        r.put("dozvola", true);
        r.put("lista", a);
        call.resolve(r);
    }

    @PluginMethod
    public void upisi(PluginCall call) {
        if (!ima()) { call.reject("DOZVOLA"); return; }
        long kal = Long.parseLong(call.getString("kal", "0"));
        String naslov = call.getString("naslov", "Termin"), opis = call.getString("opis", "");
        long od = call.getData().optLong("pocetak"), doo = call.getData().optLong("kraj");
        int min = call.getData().optInt("min", 30);
        long id = 0;
        try { id = Long.parseLong(call.getString("id", "0")); } catch (Exception e) { id = 0; }
        ContentResolver cr = getContext().getContentResolver();
        try {
            if (id > 0 && !postoji(cr, id)) id = 0;
            if (id == 0) id = nadji(cr, kal, naslov, od);
            ContentValues v = new ContentValues();
            v.put(CalendarContract.Events.DTSTART, od);
            v.put(CalendarContract.Events.DTEND, doo);
            v.put(CalendarContract.Events.TITLE, naslov);
            v.put(CalendarContract.Events.DESCRIPTION, opis);
            v.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
            v.put(CalendarContract.Events.HAS_ALARM, 1);
            if (id > 0) {
                cr.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), v, null, null);
            } else {
                v.put(CalendarContract.Events.CALENDAR_ID, kal);
                Uri u = cr.insert(CalendarContract.Events.CONTENT_URI, v);
                if (u == null) { call.reject("UPIS"); return; }
                id = Long.parseLong(u.getLastPathSegment());
            }
            cr.delete(CalendarContract.Reminders.CONTENT_URI, CalendarContract.Reminders.EVENT_ID + " = ?", new String[] { String.valueOf(id) });
            ContentValues p = new ContentValues();
            p.put(CalendarContract.Reminders.EVENT_ID, id);
            p.put(CalendarContract.Reminders.MINUTES, min);
            p.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT);
            cr.insert(CalendarContract.Reminders.CONTENT_URI, p);
            JSObject r = new JSObject();
            r.put("id", String.valueOf(id));
            call.resolve(r);
        } catch (Exception e) { call.reject("UPIS: " + e.getMessage()); }
    }

    @PluginMethod
    public void obrisi(PluginCall call) {
        if (!ima()) { call.reject("DOZVOLA"); return; }
        try {
            long id = Long.parseLong(call.getString("id", "0"));
            if (id > 0) getContext().getContentResolver().delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null);
            call.resolve();
        } catch (Exception e) { call.reject("BRISANJE: " + e.getMessage()); }
    }

    private boolean postoji(ContentResolver cr, long id) {
        try (Cursor c = cr.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id),
                new String[] { CalendarContract.Events._ID, CalendarContract.Events.DELETED }, null, null, null)) {
            return c != null && c.moveToFirst() && c.getInt(1) == 0;
        }
    }

    private long nadji(ContentResolver cr, long kal, String naslov, long od) {
        try (Cursor c = cr.query(CalendarContract.Events.CONTENT_URI, new String[] { CalendarContract.Events._ID },
                CalendarContract.Events.CALENDAR_ID + " = ? AND " + CalendarContract.Events.TITLE + " = ? AND "
                    + CalendarContract.Events.DTSTART + " = ? AND " + CalendarContract.Events.DELETED + " = 0",
                new String[] { String.valueOf(kal), naslov, String.valueOf(od) }, null)) {
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Exception e) { /* nema poklapanja */ }
        return 0;
    }
}
