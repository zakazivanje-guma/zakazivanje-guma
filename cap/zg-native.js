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
  window.ZG_APK_INFO = async function(){
    var b = ''; try{ var i = await App.getInfo(); b = 'APK ' + (i && i.build || '?'); }catch(e){ b = 'APK ?'; }
    var d = document.createElement('div'); d.style.cssText = 'position:absolute;visibility:hidden;font-size:100px;line-height:1;'; d.textContent = 'M';
    document.body.appendChild(d); var z = Math.round(parseFloat(getComputedStyle(d).fontSize)); var h = d.getBoundingClientRect().height; d.remove();
    return b + ' · slova ' + Math.round(h) + ' %';
  };

  /* 6) „Izađi“ (showExitConfirm): u Chrome-u history.back zatvara karticu; u aplikaciji zatvaramo mi */
  window.addEventListener('popstate', function(){
    setTimeout(function(){ try{ if(typeof exitConfirmed !== 'undefined' && exitConfirmed) App.exitApp(); }catch(e){} }, 0);
  });
})();
