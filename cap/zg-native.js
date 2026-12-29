/* Zakazivanje guma — most ka telefonu u Android aplikaciji (Capacitor 8.5.2, uzor Arhiva cap/arhiva-native.js).
   Učitava se SAMO u Android aplikaciji (index.html, posle cap/capacitor.js); u Chrome-u se ne učitava.
   Veb aplikacija se ne menja — ovde se zamenjuje samo ono što WebView ne ume:
   1) <a download> (rezervna kopija, Excel hotela) → Android „Sačuvaj kao“ (dodatak SacuvajKao)
   2) navigator.share sa fajlom (Rezervna kopija - podeli) → Android „Podeli“ (dodatak Share)
   3) privremena memorija (📋 u polju Telefon) → dodatak Spoljno.nalepi
   4) trake telefona u boji teme (dodatak Trake) — index.html zove ZG_TRAKE(boja) iz applyTheme
   5) prečica Kasa (dodatak Precica; stalna prečica na dug pritisak + na početni ekran) i otvaranje Kase iz prečice
   6) „Izađi“ zatvara aplikaciju (u Chrome-u history.back zatvara karticu; u aplikaciji to ne radi)
   Service worker OSTAJE (ista „sačuvana kopija prvo“ kao u Chrome-u → radi i bez interneta). */
(function(){
  var C = window.Capacitor;
  if(!(C && C.isNativePlatform && C.isNativePlatform())) return;
  var reg = (window.capacitorExports && capacitorExports.registerPlugin) || C.registerPlugin;
  var ima = function(n){ return !!(C.isPluginAvailable && C.isPluginAvailable(n)); };
  var Filesystem = reg('Filesystem'), Share = reg('Share'), App = reg('App');
  window.ZG_NATIVE = true;

  function poruka(t, info){ try{ if(typeof showBanner === 'function') showBanner(t, info ? 'info' : undefined); }catch(e){} }
  function b64(blob){
    return new Promise(function(res, rej){
      var r = new FileReader();
      r.onload = function(){ var s = String(r.result); res(s.slice(s.indexOf(',') + 1)); };
      r.onerror = function(){ rej(r.error); };
      r.readAsDataURL(blob);
    });
  }
  function bezbedno(n){ return String(n || 'fajl').replace(/[\\\/:*?"<>|\u0000-\u001f]+/g, '_').trim().slice(0, 150) || 'fajl'; }
  /* Fajl u keš aplikacije po delovima od 3 MB (kopija sa slikama vozila može biti velika — Arhiva v262: veliko odjednom kroz most ne prolazi) */
  var DEO = 3 * 1024 * 1024;   /* deljivo sa 3: svaki deo je ceo base64 */
  async function uKes(blob, putanja){
    var r, n = Math.max(1, Math.ceil(blob.size / DEO));
    for(var i = 0; i < n; i++){
      var data = await b64(blob.slice(i * DEO, (i + 1) * DEO));
      if(i === 0) r = await Filesystem.writeFile({ path: putanja, data: data, directory: 'CACHE', recursive: true });
      else await Filesystem.appendFile({ path: putanja, data: data, directory: 'CACHE' });
    }
    return r;
  }

  /* 1) preuzimanje → „Sačuvaj kao“ (zahtevi idu redom: Android otvara jedan prozor odjednom) */
  if(ima('SacuvajKao')){
    var SacuvajKao = reg('SacuvajKao'), red = Promise.resolve();
    var sacuvaj = function(href, ime){
      var p = red.then(async function(){
        var blob = await (await fetch(href)).blob();
        var fn = bezbedno(ime), putanja = 'izvoz/' + Date.now() + '/' + fn;
        await uKes(blob, putanja);
        var r = await SacuvajKao.sacuvaj({ putanja: putanja, ime: fn, mime: blob.type || 'application/octet-stream' });
        if(r && r.otkazano) poruka('Nije sačuvano.');
        else poruka('Sačuvano: „' + ((r && r.ime) || fn) + '“.', true);
      }).catch(function(e){ console.error('zg-native sačuvaj', e); poruka('Čuvanje nije uspelo: ' + (e && e.message || e)); });
      red = p;
      return p;
    };
    var origKlik = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = function(){
      if(this.hasAttribute('download') && /^(blob:|data:)/.test(this.href || '')){ sacuvaj(this.href, this.getAttribute('download') || 'fajl'); return; }
      return origKlik.call(this);
    };
  }

  /* 1a) v127 (klon Arhive v293/v442) fascikla za kopiju i kopija koja se pravi sama; stari APK nema dodatak Kopija → stari ekran */
  if(ima('SacuvajKao') && ima('Kopija')){
    var Sk = reg('SacuvajKao'), Kp = reg('Kopija'), kpN = 0;
    window.ZG_KOPIJA = {
      izaberi: function(){ return Sk.izaberiFasciklu(); },
      otpusti: function(uri){ return Sk.otpustiFasciklu({ uri: uri }); },
      jedanFajl: async function(blob, ime, uri, zadrzi){
        var fn = bezbedno(ime), putanja = 'izvoz/' + Date.now() + '/' + fn;
        await uKes(blob, putanja);
        return await Sk.uFasciklu({ putanja: putanja, uri: uri, ime: fn, mime: blob.type || 'application/json', zadrzi: zadrzi || 3 });
      },
      sacuvajKao: async function(blob, ime){
        var fn = bezbedno(ime), putanja = 'izvoz/' + Date.now() + '/' + fn;
        await uKes(blob, putanja);
        return await Sk.sacuvaj({ putanja: putanja, ime: fn, mime: blob.type || 'application/json' });
      },
      spisak: function(uri){ return Kp.spisak({ uri: uri }); },
      upisi: async function(blob, uri, ime){
        var putanja = 'kopija/' + Date.now() + '_' + (++kpN);
        await uKes(blob, putanja);
        await Kp.upisi({ uri: uri, putanja: putanja, ime: ime });
      },
      citaj: async function(uri, ime, mime){
        var delovi = [], od = 0;
        for(;;){
          var r = await Kp.deo({ uri: uri, ime: ime, od: od });
          var s = atob(r.podaci || ''), b = new Uint8Array(s.length);
          for(var i = 0; i < s.length; i++) b[i] = s.charCodeAt(i);
          delovi.push(b); od += s.length;
          if(r.kraj || !s.length) break;
        }
        return new Blob(delovi, { type: mime || '' });
      },
      obrisi: function(uri, imena){ return Kp.obrisi({ uri: uri, imena: imena }); }
    };
  }

  /* 2) deljenje fajla (Drive, mejl…): WebView nema navigator.share → dodatak Share sa fajlom iz keša */
  if(ima('Share')){
    navigator.canShare = function(d){ return !!(d && d.files && d.files.length); };
    navigator.share = async function(d){
      var f = d && d.files && d.files[0];
      if(!f) throw new DOMException('Nema fajla', 'DataError');
      var r = await uKes(f, 'deli/' + Date.now() + '/' + bezbedno(f.name));
      try{ await Share.share({ title: d.title || f.name, files: [r.uri], dialogTitle: d.title || f.name }); }
      catch(e){ if(/cancel/i.test(String(e && e.message || e))) throw new DOMException('Otkazano', 'AbortError'); throw e; }
    };
  }

  /* 3) privremena memorija */
  if(ima('Spoljno')){
    var Spoljno = reg('Spoljno');
    try{
      var cb = navigator.clipboard || {};
      Object.defineProperty(navigator, 'clipboard', { configurable: true, value: Object.assign(Object.create(cb), {
        readText: function(){ return Spoljno.nalepi().then(function(r){ return (r && r.tekst) || ''; }); },
        writeText: cb.writeText ? cb.writeText.bind(cb) : function(){ return Promise.resolve(); }
      }) });
    }catch(e){ console.error('zg-native clipboard', e); }
  }

  /* 3a) v116 AI obrada: Google AI Studio u Custom Tab-u (APK 12+; stariji APK nema „otvori“ → greška → stranica otvara sama) */
  if(ima('Spoljno')){
    var Sp2 = reg('Spoljno');
    window.ZG_SPOLJNO = {
      otvori: function(url){ return Sp2.otvori({ url: url }); },
      nalepi: function(){ return Sp2.nalepi().then(function(r){ return (r && r.tekst) || ''; }); }
    };
  }

  /* 4) trake telefona */
  if(ima('Trake')){
    var Trake = reg('Trake');
    window.ZG_TRAKE = function(boja){ try{ Trake.boja({ boja: boja }).catch(function(){}); }catch(e){} };
  }

  /* 5) prečica Kasa */
  if(ima('Precica')){
    var Pr = reg('Precica');
    window.ZG_PRECICA = {
      podrzano: function(){ return Pr.podrzano(); },
      zakaci: function(){ return Pr.zakaci(); },
      prikvacena: function(){ return Pr.prikvacena(); },
      dozvole: function(){ return Pr.dozvole(); }
    };
  }
  window.ZG_APP = {
    naPovratak: function(fn){ try{ App.addListener('resume', fn); }catch(e){} },
    naOdlazak: function(fn){ try{ App.addListener('pause', fn); }catch(e){} }
  };

  /* 5a) v111 BRZI ULAZ u Kasu (Zoran 17.12., uzor Arhiva v426): prečica otvara SAMO Kasu — ništa od ranijeg otvaranja se
     ne vidi (zg-wait sakrije stranicu dok se Kasa ne otvori; pri hladnom pokretanju to uradi MainActivity pre prvog
     iscrtavanja). Iz takve Kase ✕ i korak nazad zatvaraju APLIKACIJU (povratak na početni ekran telefona), a odlazak
     iz aplikacije (dugme za početni ekran, nedavne) takođe je zatvara — sledeće otvaranje sa ikonice je početni ekran. */
  var brzi = false;
  try{ var st = document.createElement('style'); st.textContent = 'html.zg-wait body{visibility:hidden}'; document.head.appendChild(st); }catch(e){}
  if(window.ZG_KASA_START) setTimeout(function(){ document.documentElement.classList.remove('zg-wait'); }, 4000);   /* sigurnost */
  function izadji(){ brzi = false; try{ App.exitApp(); }catch(e){} }
  function otvoriKasu(url){
    if(!/[?&]kasa=1\b/.test(String(url || ''))) return;
    var H = document.documentElement; H.classList.add('zg-wait');
    var pokusaj = function(n){
      if(typeof openKasa === 'function' && typeof overlayStack !== 'undefined' && document.readyState !== 'loading'){
        try{
          var ex = document.getElementById('exitBackdrop'); if(ex) ex.remove();
          if(typeof kasaCloseFn !== 'undefined' && kasaCloseFn && overlayStack.length === 1 && overlayStack[0] === kasaCloseFn){ brzi = true; H.classList.remove('zg-wait'); return; }
          var drugi = overlayStack.slice();
          if(drugi.length) closeOverlaysTogether(drugi);   /* sve ranije otvoreno se zatvara (i Kasa) */
          setTimeout(function(){ openKasa(); brzi = true; H.classList.remove('zg-wait'); }, drugi.length ? 120 : 0);
        }catch(e){ console.error('zg-native kasa', e); H.classList.remove('zg-wait'); }
        return;
      }
      if(n < 60) setTimeout(function(){ pokusaj(n + 1); }, 100); else H.classList.remove('zg-wait');
    };
    pokusaj(0);
  }
  try{ App.getLaunchUrl().then(function(r){ if(r && r.url) otvoriKasu(r.url); else document.documentElement.classList.remove('zg-wait'); }).catch(function(){}); }catch(e){}
  try{ App.addListener('appUrlOpen', function(e){ otvoriKasu(e && e.url); }); }catch(e){}
  function kasaSamaGore(){ return brzi && typeof kasaCloseFn !== 'undefined' && kasaCloseFn && overlayStack.length === 1 && overlayStack[0] === kasaCloseFn; }
  document.addEventListener('DOMContentLoaded', function(){
    var orig = window.closeKasa;
    if(typeof orig === 'function') window.closeKasa = function(){ if(kasaSamaGore()){ izadji(); return; } brzi = false; return orig.apply(this, arguments); };
  });
  if(ima('Precica')){ try{ reg('Precica').addListener('otisao', function(){ if(brzi) izadji(); }); }catch(e){} }

  /* 5b) v111 dugme/pokret Nazad telefona: ide kroz istoriju same aplikacije (history.back), kao u Chrome-u.
     WebView-ov sopstveni korak nazad preskače korake koje je stranica dodala bez dodira (npr. Kasa otvorena prečicom),
     pa je nazad „ništa ne radio“. Redom: pitanje Izlazak otvoreno → izlaz; Kasa iz prečice → izlaz; otvoren prozor →
     zatvara se; početni ekran → pitanje „Izlazak iz aplikacije“. */
  try{
    App.addListener('backButton', function(){
      try{
        if(document.getElementById('exitBackdrop')){ izadji(); return; }
        if(kasaSamaGore()){ izadji(); return; }
        if((typeof overlayStack !== 'undefined' && overlayStack.length) || (typeof exitTrapArmed !== 'undefined' && exitTrapArmed)){ history.back(); return; }
        if(typeof showExitConfirm === 'function') showExitConfirm(); else izadji();
      }catch(e){ console.error('zg-native nazad', e); }
    });
  }catch(e){ console.error('zg-native back', e); }
  /* „Izađi“ u pitanju Izlazak zatvara aplikaciju odmah */
  document.addEventListener('click', function(e){ if(e.target && e.target.closest && e.target.closest('#exitLeaveBtn')) setTimeout(izadji, 0); }, true);

  /* v112: broj APK-a (App.getInfo → build) i stvarna veličina slova u ovom WebView-u (font-size 100px → izmereno) */
  window.ZG_APK_INFO = async function(){   /* v113: samo broj APK-a (provera slova 125 % → 100 % završena 17.12.) */
    try{ var i = await App.getInfo(); return 'APK ' + (i && i.build || '?'); }catch(e){ return 'APK ?'; }
  };

  /* 7) v114 korak B „Ko zove“ (Zoran 17.12.): spisak klijenata po broju → telefon (dodatak Poziv); prijemnik poziva u APK-u
     pokazuje obaveštenje i kad je aplikacija zatvorena. Spisak se osvežava posle svakog upisa termina ili hotela. */
  function zgKljuc(b){ var d = String(b || '').replace(/\D/g, ''); if(d.indexOf('00') === 0) d = d.slice(2); if(d.indexOf('381') === 0) d = d.slice(3); return d.replace(/^0+/, ''); }
  window.zgKljuc = zgKljuc;
  function danTx(iso){
    var d = new Date(iso + 'T00:00:00'), t = new Date(); t.setHours(0,0,0,0);
    var n = Math.round((d - t) / 864e5);
    if(n === 0) return 'danas'; if(n === 1) return 'sutra';
    return ['ned','pon','uto','sre','čet','pet','sub'][d.getDay()] + ' ' + d.getDate() + '.' + (d.getMonth() + 1) + '.';
  }
  function iznosTx(v){ return (v === null || v === undefined || v === '') ? '' : Number(v).toLocaleString('sr-RS'); }
  function spisak(){
    var M = {}, danas = new Date(); danas.setHours(0,0,0,0);
    var dIso = danas.getFullYear() + '-' + String(danas.getMonth() + 1).padStart(2, '0') + '-' + String(danas.getDate()).padStart(2, '0');
    var grupe = {};
    var dodaj = function(k, x){ if(k.length < 6) return; (grupe[k] = grupe[k] || { t: [], h: [] })[x.h ? 'h' : 't'].push(x.v); };
    (typeof items !== 'undefined' ? items : []).forEach(function(it){ if(it && it.telefon) dodaj(zgKljuc(it.telefon), { v: it }); });
    (typeof hotel !== 'undefined' ? hotel : []).forEach(function(h){ if(h && h.telefon) dodaj(zgKljuc(h.telefon), { h: true, v: h }); });
    Object.keys(grupe).forEach(function(k){
      var g = grupe[k];
      var zak = g.t.filter(function(it){ return !it.zavrseno && !it.otkazano && it.datum >= dIso; }).sort(function(a, b){ return (a.datum + a.vreme).localeCompare(b.datum + b.vreme); });
      var zav = g.t.filter(function(it){ return it.zavrseno && !it.otkazano; }).sort(function(a, b){ return String(b.zavrseno).localeCompare(String(a.zavrseno)); });
      var hot = g.h.filter(function(h){ return h.status !== 'zavrseno'; })[0] || null;
      var izvor = zak[0] || hot || zav[0] || g.t[0] || g.h[0];
      var auta = {}; g.t.concat(g.h).forEach(function(x){ var a = String(x.auto || '').trim(); if(a) auta[a.toLowerCase()] = a; });
      var spAuta = Object.keys(auta).map(function(x){ return auta[x]; });
      var l = [];
      if(spAuta.length > 1) l.push(spAuta.length + ' auta: ' + spAuta.join(', '));
      else { var r = [izvor.auto, izvor.dimenzije || (izvor.dimZ || izvor.dimL), izvor.tablica].filter(function(x){ return x && String(x).trim(); }).join(' · '); if(r) l.push(r); }
      if(zak[0]){ var iz = iznosTx(zak[0].iznos); l.push('Termin: ' + danTx(zak[0].datum) + ' ' + (zak[0].vreme || '') + (iz ? ' · ' + iz : '')); }
      if(hot) l.push('🏨 Hotel br. ' + (hot.mesto || '?') + (hot.status === 'sporno' ? ' ⚠ sporno' : '') + (hot.kod ? ' · kod nas: ' + hot.kod : ''));
      var o = spAuta.length > 1 ? 'q:' + (izvor.ime || '') : zak[0] ? 't:' + zak[0].id : hot ? 'h:' + hot.id : zav[0] ? 't:' + zav[0].id : (g.h[0] ? 'h:' + g.h[0].id : 't:' + g.t[0].id);
      M[k] = { n: String(izvor.ime || 'Klijent'), l: l, o: o };
    });
    return M;
  }
  if(ima('Poziv')){
    var Pz = reg('Poziv'), pzOn = false, pzT = null;
    var posalji = function(){ if(!pzOn) return; try{ Pz.spisak({ mapa: spisak() }).catch(function(e){ console.error('zg-native spisak', e); }); }catch(e){} };
    var kasnije = function(){ clearTimeout(pzT); pzT = setTimeout(posalji, 1500); };
    window.ZG_POZIV = {
      stanje: function(){ return Pz.stanje().then(function(r){ pzOn = !!(r && r.ukljuceno); return r || {}; }); },
      ukljuci: function(){ return Pz.ukljuci().then(function(r){ pzOn = !!(r && r.ukljuceno); if(pzOn) posalji(); return r || {}; }); },
      iskljuci: function(){ return Pz.iskljuci().then(function(r){ pzOn = false; return r || {}; }); },
      dozvolaKartica: function(){ return Pz.dozvolaKartica(); },   /* v118: Prikaz preko drugih aplikacija */
      spisak: spisak
    };
    var origSet = Storage.prototype.setItem;
    Storage.prototype.setItem = function(k, v){ var r = origSet.apply(this, arguments); if(this === window.localStorage && (k === 'zg:items' || k === 'zg:hotel')) kasnije(); return r; };
    document.addEventListener('DOMContentLoaded', function(){ setTimeout(function(){ window.ZG_POZIV.stanje().then(function(){ posalji(); }).catch(function(){}); }, 800); });
  }
  /* 8) v115 korak C: Google kalendar = kalendar telefona (dodatak Kalendar; logika ostaje u index.html, blok GOOGLE KALENDAR) */
  if(ima('Kalendar')){
    var Kl = reg('Kalendar');
    window.ZG_KAL = {
      kalendari: function(){ return Kl.kalendari(); },
      upisi: function(o){ return Kl.upisi(o); },
      obrisi: function(id){ return Kl.obrisi({ id: String(id) }); }
    };
  }
  /* dodir na obaveštenje „Ko zove“: …?poziv=t:ID (termin) | h:ID (hotel kartica) | q:ime (pretraga — više auta) */
  function otvoriKlijenta(url){
    var m = /[?&]poziv=([^&#]+)/.exec(String(url || '')); if(!m) return;
    var c = decodeURIComponent(m[1]), vrsta = c.slice(0, 2), id = c.slice(2);
    var pokusaj = function(n){
      if(typeof openItemForm !== 'function' || typeof overlayStack === 'undefined' || document.readyState === 'loading'){ if(n < 60) setTimeout(function(){ pokusaj(n + 1); }, 100); return; }
      try{
        var ex = document.getElementById('exitBackdrop'); if(ex) ex.remove();
        var drugi = overlayStack.slice(); if(drugi.length) closeOverlaysTogether(drugi);
        setTimeout(function(){
          if(vrsta === 't:' && typeof getItem === 'function' && getItem(id)) openItemForm(id);
          else if(vrsta === 'h:' && typeof openHotelCard === 'function') openHotelCard(id);
          else if(vrsta === 'q:' && typeof toggleSearch === 'function'){ toggleSearch(); setTimeout(function(){ setSearch(id); }, 60); }
        }, drugi.length ? 150 : 0);
      }catch(e){ console.error('zg-native poziv', e); }
    };
    pokusaj(0);
  }
  try{ App.getLaunchUrl().then(function(r){ otvoriKlijenta(r && r.url); }).catch(function(){}); }catch(e){}
  try{ App.addListener('appUrlOpen', function(e){ otvoriKlijenta(e && e.url); }); }catch(e){}

  /* 6) „Izađi“ (showExitConfirm): u Chrome-u history.back zatvara karticu; u aplikaciji zatvaramo mi */
  window.addEventListener('popstate', function(){
    setTimeout(function(){ try{ if(typeof exitConfirmed !== 'undefined' && exitConfirmed) App.exitApp(); }catch(e){} }, 0);
  });
})();
