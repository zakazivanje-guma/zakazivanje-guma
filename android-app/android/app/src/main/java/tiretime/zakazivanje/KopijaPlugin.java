package tiretime.zakazivanje;

import android.content.ContentResolver;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.util.Base64;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;

/* v127 (Zoran 30.12.2026., klon Arhive v442): rezervna kopija koja se pravi sama i upisuje SAMO razliku. U izabranoj fascikli (pravo je
   uzeo SacuvajKaoPlugin.izaberiFasciklu) stoji „Zakazivanje guma“: spisak-<vreme>-<termina>-<hotel>.json, .nomedia, Slike/.
   Logika (šta fali, šta se briše) je u index.html, blok KOPIJA SAMA; ovde su samo četiri radnje, redom u jednoj niti:
   - spisak({uri}) → {nemaPrava} | {fajlovi:[[ime, veličina]…], slobodno} (ime = „Slike/x.jpg“; slobodno −1 = nepoznato)
   - upisi({uri, putanja, ime}) fajl iz keša → fascikla; uspeh tek kad je veličina upisanog fajla proverena
   - deo({uri, ime, od}) → {podaci base64, kraj}
   - obrisi({uri, imena:[…]})
   Zvanično: developer.android.com DocumentsContract (createDocument, deleteDocument), Storage Access Framework. */
@CapacitorPlugin(name = "Kopija")
public class KopijaPlugin extends Plugin {
    private static final String KOREN = "Zakazivanje guma";
    private static final String TIP = "application/octet-stream";   // ime fajla ostaje tačno kakvo je zadato
    private static final int DEO = 3 * 1024 * 1024;   // deljivo sa 3: svaki deo je ceo base64
    private final ExecutorService red = Executors.newSingleThreadExecutor();
    private final Map<String, String> idevi = new HashMap<>();   // „Slike/x.jpg“ ili „Slike“ → id dokumenta; „“ = KOREN
    private String zaUri = null;

    private ContentResolver cr() { return getContext().getContentResolver(); }

    private boolean pravo(String uri) {
        if (uri == null || uri.isEmpty()) return false;
        for (UriPermission p : cr().getPersistedUriPermissions())
            if (p.isWritePermission() && p.isReadPermission() && p.getUri().toString().equals(uri)) return true;
        return false;
    }

    private interface Red { void uzmi(String id, String ime, boolean fascikla, long vel) throws Exception; }

    private void deca(Uri tree, String id, Red r) throws Exception {
        Uri u = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        try (Cursor c = cr().query(u, new String[] { Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE }, null, null, null)) {
            if (c == null) throw new Exception("fascikla ne odgovara");
            while (c.moveToNext())
                r.uzmi(c.getString(0), c.getString(1), Document.MIME_TYPE_DIR.equals(c.getString(2)), c.isNull(3) ? 0 : c.getLong(3));
        }
    }

    /* čita stanje fascikle; lista == null → samo popuni mapu */
    private void procitaj(String uri, JSArray lista) throws Exception {
        idevi.clear(); zaUri = null;
        Uri tree = Uri.parse(uri);
        deca(tree, DocumentsContract.getTreeDocumentId(tree), (id, ime, f, v) -> { if (f && KOREN.equals(ime)) idevi.put("", id); });
        if (idevi.containsKey("")) {
            Map<String, String> pod = new HashMap<>();
            deca(tree, idevi.get(""), (id, ime, f, v) -> {
                if (ime == null) return;
                idevi.put(ime, id);
                if (f) pod.put(ime, id); else if (lista != null) lista.put(par(ime, v));
            });
            for (Map.Entry<String, String> e : pod.entrySet())
                deca(tree, e.getValue(), (id, ime, f, v) -> {
                    if (f || ime == null) return;
                    idevi.put(e.getKey() + "/" + ime, id);
                    if (lista != null) lista.put(par(e.getKey() + "/" + ime, v));
                });
        }
        zaUri = uri;
    }

    private static JSONArray par(String ime, long v) { JSONArray a = new JSONArray(); a.put(ime); a.put(v); return a; }

    private Uri doc(Uri tree, String id) { return DocumentsContract.buildDocumentUriUsingTree(tree, id); }

    private String fascikla(Uri tree, String kljuc, String roditelj, String ime) throws Exception {
        String id = idevi.get(kljuc);
        if (id != null) return id;
        Uri u = DocumentsContract.createDocument(cr(), doc(tree, roditelj), Document.MIME_TYPE_DIR, ime);
        if (u == null) throw new Exception("fascikla nije napravljena");
        id = DocumentsContract.getDocumentId(u);
        idevi.put(kljuc, id);
        return id;
    }

    private static boolean losIme(String ime) { return ime == null || ime.isEmpty() || ime.contains("..") || ime.startsWith("/") || ime.endsWith("/") || ime.indexOf('/') != ime.lastIndexOf('/'); }

    private long slobodno(String uri) {
        try {
            if (!DocumentsContract.getTreeDocumentId(Uri.parse(uri)).startsWith("primary:")) return -1;   // SD kartica i drugo: ne zna se
            return new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes();
        } catch (Exception e) { return -1; }
    }

    /* veličina upisanog fajla i stvarno ime (sistem sme da ga promeni) */
    private Object[] stanje(Uri u) throws Exception {
        try (Cursor c = cr().query(u, new String[] { Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE }, null, null, null)) {
            if (c == null || !c.moveToFirst()) throw new Exception("upisan fajl se ne vidi");
            return new Object[] { c.getString(0), c.isNull(1) ? -1L : c.getLong(1) };
        }
    }

    @PluginMethod
    public void spisak(PluginCall call) {
        final String uri = call.getString("uri");
        red.execute(() -> {
            JSObject r = new JSObject();
            if (!pravo(uri)) { r.put("nemaPrava", true); call.resolve(r); return; }
            try {
                File[] ost = new File(getContext().getCacheDir(), "kopija").listFiles();   // ostatak prekinutog prenosa
                if (ost != null) for (File x : ost) x.delete();
                JSArray l = new JSArray();
                procitaj(uri, l);
                r.put("fajlovi", l);
                r.put("slobodno", slobodno(uri));
                call.resolve(r);
            } catch (Exception e) { zaUri = null; call.reject("SPISAK: " + e.getMessage()); }
        });
    }

    @PluginMethod
    public void upisi(PluginCall call) {
        final String uri = call.getString("uri"), ime = call.getString("ime"), p = call.getString("putanja");
        red.execute(() -> {
            if (p == null || p.contains("..")) { call.reject("NEMA_FAJLA"); return; }
            File f = new File(getContext().getCacheDir(), p);
            Uri cilj = null;
            boolean gotovo = false;
            try {
                if (!f.isFile()) throw new Exception("NEMA_FAJLA");
                if (losIme(ime)) throw new Exception("IME");
                if (!pravo(uri)) throw new Exception("PRAVO");
                if (!uri.equals(zaUri)) procitaj(uri, null);
                Uri tree = Uri.parse(uri);
                String gde = fascikla(tree, "", DocumentsContract.getTreeDocumentId(tree), KOREN), samo = ime;
                int k = ime.indexOf('/');
                if (k > 0) { gde = fascikla(tree, ime.substring(0, k), gde, ime.substring(0, k)); samo = ime.substring(k + 1); }
                String id = idevi.get(ime);
                cilj = id != null ? doc(tree, id) : DocumentsContract.createDocument(cr(), doc(tree, gde), TIP, samo);
                if (cilj == null) throw new Exception("fajl nije napravljen");
                try (InputStream in = new FileInputStream(f); ParcelFileDescriptor pfd = cr().openFileDescriptor(cilj, "wt")) {
                    if (pfd == null) throw new Exception("nema izlaza");
                    try (FileOutputStream out = new FileOutputStream(pfd.getFileDescriptor())) {
                        byte[] b = new byte[1 << 16];
                        int n;
                        while ((n = in.read(b)) > 0) out.write(b, 0, n);
                        out.flush();
                        if (k < 0) pfd.getFileDescriptor().sync();   // spisak: na disku pre nego što se obriše stariji
                    }
                }
                Object[] s = stanje(cilj);
                if (!samo.equals(s[0])) throw new Exception("ime promenjeno: " + s[0]);
                if ((long) s[1] != f.length()) throw new Exception("veličina " + s[1] + " umesto " + f.length());
                idevi.put(ime, DocumentsContract.getDocumentId(cilj));
                gotovo = true;
                call.resolve();
            } catch (Exception e) {
                call.reject("UPIS: " + e.getMessage());
            } finally {
                if (!gotovo) {
                    zaUri = null;
                    if (cilj != null) try { DocumentsContract.deleteDocument(cr(), cilj); } catch (Exception e) { /* sledeća kopija ga dopuni */ }
                }
                f.delete();
            }
        });
    }

    @PluginMethod
    public void deo(PluginCall call) {
        final String uri = call.getString("uri"), ime = call.getString("ime");
        Object ov = call.getData().opt("od");
        final long od = ov instanceof Number ? ((Number) ov).longValue() : 0L;   // Integer ili Long (pouka v253)
        red.execute(() -> {
            try {
                if (!pravo(uri)) throw new Exception("PRAVO");
                if (!uri.equals(zaUri)) procitaj(uri, null);
                String id = idevi.get(ime);
                if (id == null) throw new Exception("NEMA");
                try (ParcelFileDescriptor pfd = cr().openFileDescriptor(doc(Uri.parse(uri), id), "r")) {
                    if (pfd == null) throw new Exception("nema ulaza");
                    try (FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
                        long vel = in.getChannel().size();
                        in.getChannel().position(od);
                        byte[] b = new byte[(int) Math.max(0, Math.min(DEO, vel - od))];
                        int n = 0, r;
                        while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
                        if (n < b.length) throw new Exception("fajl je kraći");
                        JSObject o = new JSObject();
                        o.put("podaci", Base64.encodeToString(b, Base64.NO_WRAP));
                        o.put("duzina", n);
                        o.put("kraj", od + n >= vel);
                        call.resolve(o);
                    }
                }
            } catch (Exception e) { call.reject("DEO: " + e.getMessage()); }
        });
    }

    @PluginMethod
    public void obrisi(PluginCall call) {
        final String uri = call.getString("uri");
        final JSONArray imena = call.getData().optJSONArray("imena");
        red.execute(() -> {
            int n = 0;
            try {
                if (!pravo(uri)) throw new Exception("PRAVO");
                if (!uri.equals(zaUri)) procitaj(uri, null);
                for (int i = 0; imena != null && i < imena.length(); i++) {
                    String ime = imena.optString(i), id = losIme(ime) ? null : idevi.get(ime);
                    if (id == null) continue;
                    try { if (DocumentsContract.deleteDocument(cr(), doc(Uri.parse(uri), id))) { idevi.remove(ime); n++; } }
                    catch (Exception e) { /* sledeća kopija pokuša ponovo */ }
                }
                JSObject r = new JSObject(); r.put("obrisano", n); call.resolve(r);
            } catch (Exception e) { call.reject("BRISANJE: " + e.getMessage()); }
        });
    }
}
