/* Zero-Text — page interactions */
(function(){
  'use strict';
  var reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  /* ---------- 1. live AR viewfinder ---------- */
  var vf = document.getElementById('vf');
  if (vf){
    var layer = document.getElementById('vfl');
    var say = document.getElementById('vfsay');
    var cap = document.getElementById('vfcap');
    var wave = document.getElementById('vfw');
    var hint = document.getElementById('vfhint');
    if (hint && window.matchMedia('(hover: none)').matches) hint.textContent = 'Tap a component';
    var spots = [
      {x:33,y:33,w:17,h:16,label:'BREADBOARD',kind:'ok'},
      {x:54,y:43,w:13,h:15,label:'LED \u00b7 REVERSED',kind:'warn',
       line:'Ruko, pehle LED ki polarity check karo, phir 5V lagana.'},
      {x:67,y:34,w:15,h:13,label:'GROUND RAIL',kind:'ok'},
      {x:20,y:52,w:15,h:14,label:'PROBE POINT',kind:'ok'}
    ];
    var boxes = spots.map(function(s,i){
      var d = document.createElement('div');
      d.className = 'abox' + (s.kind === 'warn' ? ' warn' : '');
      d.style.left = s.x + '%'; d.style.top = s.y + '%';
      d.style.width = s.w + '%'; d.style.height = s.h + '%';
      var l = document.createElement('span'); l.className = 'lbl2'; l.textContent = s.label;
      d.appendChild(l); layer.appendChild(d); return d;
    });
    var vec = document.createElementNS('http://www.w3.org/2000/svg','svg');
    vec.setAttribute('class','avector'); vec.setAttribute('viewBox','0 0 100 100');
    vec.setAttribute('preserveAspectRatio','none');
    vec.innerHTML = '<path d="M50 92 L50 70"/><path d="M50 70 l-3 6 l6 0 z"/>';
    layer.appendChild(vec);

    var active = -1;
    function pick(px, py){
      var best = -1, bestD = 1e9;
      spots.forEach(function(s,i){
        var cx = s.x + s.w/2, cy = s.y + s.h/2;
        var d = Math.hypot(px - cx, py - cy);
        if (d < bestD){ bestD = d; best = i; }
      });
      return bestD < 22 ? best : -1;
    }
    function show(i){
      if (i === active) return;
      active = i;
      boxes.forEach(function(b,j){ b.classList.toggle('on', j === i); });
      vec.classList.toggle('on', i > -1);
      hint.classList.add('off');
      var s = i > -1 ? spots[i] : null;
      if (!s){
        cap.classList.remove('warn'); wave.classList.remove('on');
        say.textContent = 'Move across the desk';
        return;
      }
      var warn = s.kind === 'warn';
      cap.classList.toggle('warn', warn);
      wave.classList.toggle('on', warn);
      if (warn){
        say.textContent = s.line;
        vec.querySelector('path').setAttribute('d','M50 96 L' + (s.x + s.w/2) + ' ' + (s.y + s.h + 6));
      } else {
        say.textContent = s.label + ' locked \u00b7 holding position';
        vec.querySelector('path').setAttribute('d','M50 96 L' + (s.x + s.w/2) + ' ' + (s.y + s.h + 6));
      }
    }
    vf.addEventListener('pointermove', function(e){
      var r = vf.getBoundingClientRect();
      show(pick((e.clientX - r.left) / r.width * 100, (e.clientY - r.top) / r.height * 100));
    });
    vf.addEventListener('pointerleave', function(){ show(-1); });
    vf.addEventListener('click', function(e){
      var r = vf.getBoundingClientRect();
      show(pick((e.clientX - r.left) / r.width * 100, (e.clientY - r.top) / r.height * 100));
    });
    if (reduce){ show(1); }
  }

  /* ---------- 2. barge-in latency race ---------- */
  var raceBtn = document.getElementById('raceBtn');
  if (raceBtn){
    var laneC = document.getElementById('laneCloud'), laneE = document.getElementById('laneEdge');
    var msC = document.getElementById('msCloud'), msE = document.getElementById('msEdge');
    var stC = document.getElementById('stCloud'), stE = document.getElementById('stEdge');
    var barC = document.getElementById('barCloud'), barE = document.getElementById('barEdge');
    var running = false;
    function resetRace(){
      [laneC,laneE].forEach(function(l){ l.classList.remove('fire');
        [].forEach.call(l.querySelectorAll('.lane-steps li'), function(li){ li.classList.remove('on'); }); });
      msC.textContent = '0 ms'; msE.textContent = '0 ms';
      stC.textContent = 'idle'; stE.textContent = 'idle';
      barC.style.width = '0%'; barE.style.width = '0%';
    }
    function fireLane(lane, msEl, stEl, bar, end, text){
      lane.classList.add('fire');
      var steps = lane.querySelectorAll('.lane-steps li');
      var t0 = Date.now();
      var iv = setInterval(function(){
        var el = Date.now() - t0;
        if (el >= end){
          el = end;
          clearInterval(iv);
          stEl.textContent = text;
        }
        msEl.textContent = Math.round(el) + ' ms';
        bar.style.width = Math.min(100, el / end * 100) + '%';
        [].forEach.call(steps, function(li){
          if (el >= +li.dataset.at && !li.classList.contains('on')) li.classList.add('on');
        });
      }, 30);
    }
    raceBtn.addEventListener('click', function(){
      if (running) return;
      running = true; resetRace();
      fireLane(laneE, msE, stE, barE, 180, 'hand frozen mid-motion');
      fireLane(laneC, msC, stC, barC, 2400, 'warning lands after the short');
      setTimeout(function(){ running = false; }, 2600);
    });
  }

  /* ---------- 3. dissolving chat box ---------- */
  var dsBar = document.getElementById('dsbar');
  if (dsBar){
    var dsText = document.getElementById('dstext');
    var dsAp = document.getElementById('dsap');
    var dsSec = document.getElementById('dissolve');
    var chars = [];
    var raw = dsText.textContent;
    dsText.textContent = '';
    for (var ci = 0; ci < raw.length; ci++){
      var sp = document.createElement('span');
      sp.textContent = raw[ci] === ' ' ? '\u00a0' : raw[ci];
      dsText.appendChild(sp); chars.push(sp);
    }
    var seeded = chars.map(function(_,i){ return ((i * 37) % 100) / 100 - 0.5; });
    var raf = false;
    function paint(){
      raf = false;
      var r = dsSec.getBoundingClientRect();
      var vh = window.innerHeight || 800;
      var p = (vh * 0.72 - r.top) / (vh * 0.5);
      p = Math.max(0, Math.min(1, p));
      dsBar.style.opacity = String(Math.max(0, 1 - p * 1.25));
      dsBar.style.transform = 'translateY(' + (-p * 14) + 'px)';
      chars.forEach(function(c,i){
        var k = Math.max(0, p * 1.15 - 0.12);
        c.style.transform = 'translate(' + (seeded[i] * 90 * k) + 'px,' + (seeded[i] * -70 * k) + 'px) rotate(' + (seeded[i] * 120 * k) + 'deg)';
        c.style.opacity = String(Math.max(0, 1 - k * 1.5));
      });
      dsAp.style.opacity = String(Math.max(0, (p - 0.45) * 1.9));
    }
    function onScroll(){ paint(); }
    window.addEventListener('scroll', onScroll, {passive:true});
    window.addEventListener('resize', onScroll);
    paint();
  }

  /* ---------- 4. socratic dial ---------- */
  var dial = document.getElementById('dialrange');
  if (dial){
    var art = document.querySelector('.dial-art');
    var num = document.getElementById('dialnum');
    var title = document.getElementById('dialtitle');
    var body = document.getElementById('dialbody');
    var levels = [
      {n:'1', t:'A subtle nudge', b:'Zero-Text sees the hesitation and says one quiet thing. It does not point yet.'},
      {n:'2', t:'A guiding question', b:'"What happens to current here if resistance doubles?" It still hands you nothing.'},
      {n:'3', t:'A visual AR lock', b:'The arrow lands on the exact step on the paper. Never the final answer.'}
    ];
    function setLevel(v){
      var L = levels[v-1];
      num.textContent = L.n; title.textContent = L.t; body.textContent = L.b;
      art.className = 'dial-art l' + v;
    }
    dial.addEventListener('input', function(){ setLevel(+dial.value); });
    setLevel(1);
  }

  /* ---------- 5. edge telemetry hud ---------- */
  var airBtn = document.getElementById('airBtn');
  if (airBtn){
    var note = document.getElementById('hudNote');
    var tUp = document.getElementById('tUp');
    var upTile = tUp.closest('.tile');
    var cloud = false, upVal = 0, upTimer = null;
    function setAir(on){
      airBtn.setAttribute('aria-pressed', on ? 'true' : 'false');
      airBtn.textContent = on ? 'Airplane mode: on' : 'Airplane mode: off';
      note.textContent = on ? 'Wi-Fi off. Nothing leaves the phone.' : 'Wi-Fi on. Frames are leaving the phone.';
      cloud = !on;
      upTile.style.borderColor = on ? '' : 'rgba(255,162,58,.5)';
      tUp.style.color = on ? '' : 'var(--amber)';
      clearInterval(upTimer);
      if (!on){
        upTimer = setInterval(function(){
          upVal += 24;
          tUp.innerHTML = upVal + ' <em>KB</em>';
        }, 700);
      } else {
        upVal = 0;
        tUp.innerHTML = '0 <em>KB</em>';
      }
    }
    airBtn.addEventListener('click', function(){
      setAir(airBtn.getAttribute('aria-pressed') !== 'true');
    });
    setAir(true);
  }

  /* ---------- 6. 1:60 classroom grid ---------- */
  var desks = document.getElementById('desks');
  if (desks){
    var btn = document.getElementById('ratioBtn');
    var note2 = document.getElementById('ratioNote');
    var title2 = document.getElementById('ratioTitle');
    var cells = [];
    for (var i = 0; i < 60; i++){
      var d = document.createElement('span');
      d.className = 'desk';
      if (i === 0) d.classList.add('teacher');
      desks.appendChild(d); cells.push(d);
    }
    var live = true, stuckTimer = null, lit = false;
    function tickStuck(){
      if (!live) return;
      var free = cells.filter(function(c){ return !c.classList.contains('stuck') && !c.classList.contains('teacher'); });
      if (!free.length) return;
      free[Math.floor(Math.random() * free.length)].classList.add('stuck');
    }
    stuckTimer = setInterval(tickStuck, 420);
    for (var k = 0; k < 4; k++) setTimeout(tickStuck, 120 * k);
    btn.addEventListener('click', function(){
      lit = !lit;
      if (lit){
        live = false;
        cells.forEach(function(c){ c.classList.remove('stuck'); c.classList.add('lit'); });
        btn.textContent = 'Reset the room';
        title2.textContent = 'Sixty desks, each one taught.';
        note2.textContent = 'Every desk gets its own vernacular voice and AR guidance. The teacher goes where a person is actually needed.';
      } else {
        live = true;
        cells.forEach(function(c){ c.classList.remove('lit','stuck'); });
        btn.textContent = 'Activate Zero-Text';
        title2.textContent = 'The room outruns one person.';
        note2.textContent = 'Red marks are students stuck mid-step. One teacher can only reach one corner.';
      }
    });
  }

  /* ---------- 7. voice orb ---------- */
  var orbBtn = document.getElementById('orbBtn');
  if (orbBtn){
    var panel = document.getElementById('orbPanel');
    var answer = document.getElementById('orbAnswer');
    var lines = {
      hi: {t:'\u092f\u0947 LED \u0909\u0932\u091f\u0940 \u0932\u0917\u0940 \u0939\u0948 \u2014 \u092a\u0939\u0932\u0947 \u091b\u094b\u091f\u093e \u092a\u0948\u0930 \u0917\u094d\u0930\u093e\u0909\u0902\u0921 \u092e\u0947\u0902 \u0921\u093e\u0932\u094b\u0964', ar:'LED \u00b7 flipped'},
      or: {t:'\u0b0f\u0b39\u0b3f LED \u0b13\u0b32\u0b1f\u0b3e \u0b05\u0b1b\u0b3f \u2014 \u0b1b\u0b4b\u0b1f \u0b17\u0b4b\u0b21\u0b3c \u0b2a\u0b4d\u0b30\u0b25\u0b2e\u0b47 \u0b17\u0b4d\u0b30\u0b3e\u0b09\u0b23\u0b4d\u0b21\u0b30\u0b47 \u0b32\u0b17\u0b3e\u0b05\u0964', ar:'LED \u00b7 flipped'},
      ta: {t:'\u0b87\u0ba8\u0bcd\u0ba4 LED \u0ba4\u0bb2\u0bc8\u0b95\u0bc0\u0bb4\u0bbe\u0b95 \u0b89\u0bb3\u0bcd\u0bb3\u0ba4\u0bc1 \u2014 \u0b9a\u0bbf\u0bb1\u0bbf\u0baf \u0b95\u0bbe\u0bb2\u0bc8 \u0b95\u0bbf\u0bb0\u0bb5\u0bc1\u0ba3\u0bcd\u0b9f\u0bbf\u0bb2\u0bcd \u0bb5\u0bc8\u0baf\u0bc1\u0b99\u0bcd\u0b95\u0bb3\u0bcd.', ar:'LED \u00b7 flipped'},
      hinglish: {t:'Ruko, pehle LED ki polarity check karo, phir 5V lagana.', ar:'LED \u00b7 flipped'}
    };
    var arSvg = '<svg viewBox="0 0 200 60" width="100%" height="46"><rect x="6" y="14" width="188" height="32" rx="6" fill="none" stroke="rgba(242,238,231,.18)"/><circle cx="42" cy="30" r="9" fill="none" stroke="#22D3EE" stroke-width="1.6"/><path d="M120 30 h44" stroke="#22D3EE" stroke-width="1.6"/><path d="M164 30 l-7 -4 v8 z" fill="#22D3EE"/><text x="62" y="34" fill="#9A948C" font-family="monospace" font-size="9">anode \u2192 ground</text></svg>';
    orbBtn.addEventListener('click', function(){
      var open = panel.hasAttribute('hidden');
      if (open){ panel.removeAttribute('hidden'); } else { panel.setAttribute('hidden',''); }
      orbBtn.setAttribute('aria-expanded', open ? 'true' : 'false');
    });
    [].forEach.call(panel.querySelectorAll('.orb-chips button'), function(b){
      b.addEventListener('click', function(){
        var L = lines[b.dataset.l];
        answer.innerHTML = '<div class="oa-line"><span class="oa-wave"><i></i><i></i><i></i><i></i><i></i></span><p>' + L.t + '</p></div><div class="oa-ar">' + arSvg + '</div>';
      });
    });
  }
})();

/* ---------- motion layer ---------- */
(function(){
  var reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (reduce) return;
  var targets = document.querySelectorAll('.sec, .card, .pillar, .stat, .tile, .lane, .desks, .dial, .race, .hud, .ratio, .tabs');
  if ('IntersectionObserver' in window){
    var io = new IntersectionObserver(function(entries){
      entries.forEach(function(en){
        if (en.isIntersecting){ en.target.classList.add('in'); io.unobserve(en.target); }
      });
    }, {rootMargin:'0px 0px -12% 0px', threshold:0.08});
    [].forEach.call(targets, function(t){
      if (!t.classList.contains('sec')) t.classList.add('reveal');
      io.observe(t);
    });
    setTimeout(function(){
      [].forEach.call(document.querySelectorAll('.reveal'), function(t){ t.classList.add('in'); });
    }, 1600);
  }
  document.addEventListener('pointermove', function(e){
    var el = e.target.closest && e.target.closest('.card, .tile, .btn');
    if (!el) return;
    var r = el.getBoundingClientRect();
    el.style.setProperty('--mx', ((e.clientX - r.left) / r.width * 100) + '%');
    el.style.setProperty('--my', ((e.clientY - r.top) / r.height * 100) + '%');
  }, {passive:true});
  var vf = document.querySelector('.vf');
  if (vf){
    var ticking = false;
    window.addEventListener('scroll', function(){
      if (ticking) return;
      ticking = true;
      requestAnimationFrame(function(){
        var y = window.scrollY || 0;
        vf.style.transform = 'translateY(' + Math.min(y * 0.06, 26) + 'px) scale(' + (1 + Math.min(y * 0.00006, 0.02)) + ')';
        ticking = false;
      });
    }, {passive:true});
  }
})();


  /* ---------- scenario tabs ---------- */
  (function(){
    var tabs=[].slice.call(document.querySelectorAll('.tab'));
    var panels=[].slice.call(document.querySelectorAll('.panel'));
    if(!tabs.length||!panels.length) return;
    function show(i){
      tabs.forEach(function(t,j){
        var on=j===i;
        t.classList.toggle('is-on',on);
        t.setAttribute('aria-selected',on?'true':'false');
      });
      panels.forEach(function(p,j){
        var on=j===i;
        p.classList.toggle('is-on',on);
        if(on) p.removeAttribute('hidden'); else p.setAttribute('hidden','');
      });
    }
    tabs.forEach(function(t,i){
      t.addEventListener('click',function(){ show(i); });
      t.addEventListener('keydown',function(e){
        if(e.key==='ArrowRight'){ e.preventDefault(); var n=(i+1)%tabs.length; tabs[n].focus(); show(n); }
        if(e.key==='ArrowLeft'){ e.preventDefault(); var p=(i-1+tabs.length)%tabs.length; tabs[p].focus(); show(p); }
      });
    });
    show(Math.max(0,tabs.findIndex(function(t){return t.classList.contains('is-on');})));
  })();

/* ============ motion: cursor parallax, edge micro-labels, scroll ============ */
(function(){
  var root=document.documentElement, mx=0,my=0,tx=0,ty=0;
  var cur=document.getElementById('e-cur');
  addEventListener('pointermove',function(e){
    tx=(e.clientX/window.innerWidth-.5)*2;
    ty=(e.clientY/window.innerHeight-.5)*2;
    if(cur) cur.textContent='X '+pad(Math.round(e.clientX),3)+' \u00B7 Y '+pad(Math.round(e.clientY),3);
  },{passive:true});
  function pad(n,l){var s=String(n);while(s.length<l)s='0'+s;return s;}
  function loop(){
    mx+=(tx-mx)*.055; my+=(ty-my)*.055;
    root.style.setProperty('--mx',mx.toFixed(4));
    root.style.setProperty('--my',my.toFixed(4));
    requestAnimationFrame(loop);
  }
  loop();

  var secs=[].slice.call(document.querySelectorAll('section'));
  var eSec=document.getElementById('e-sec'), eScr=document.getElementById('e-scroll');
  function onScroll(){
    var max=Math.max(1,document.documentElement.scrollHeight-window.innerHeight);
    if(eScr) eScr.textContent='SCROLL '+pad(Math.round(Math.min(1,window.scrollY/max)*100),3);
    var cur=null;
    for(var i=0;i<secs.length;i++){
      if(secs[i].getBoundingClientRect().top<=window.innerHeight*.45) cur=secs[i];
    }
    if(eSec){
      if(cur){
        var tag=cur.querySelector('.tag'), n=cur.getAttribute('data-n')||pad(secs.indexOf(cur),2);
        var names={top:'HERO',shift:'THE SHIFT',teach:'HOW IT TEACHES',labs:'CLASSROOMS & LABS',silicon:'EDGE SILICON',vision:'VISION'};
        var lab=names[cur.id]||(tag&&tag.textContent.replace(/^[0-9]+\s*/,''))||'HERO';
        eSec.textContent=n+' / '+lab.replace(/\s+/g,' ').trim().toUpperCase();
      } else { eSec.textContent='00 / HERO'; }
    }
  }
  addEventListener('scroll',onScroll,{passive:true}); addEventListener('resize',onScroll); onScroll();

  var clk=document.getElementById('e-clock');
  function tick(){ if(clk){var d=new Date();
    clk.textContent=pad(d.getHours(),2)+':'+pad(d.getMinutes(),2)+':'+pad(d.getSeconds(),2);} }
  tick(); setInterval(tick,1000);

  /* stagger reveal on section children */
  if('IntersectionObserver' in window){
    var io=new IntersectionObserver(function(en){
      en.forEach(function(x){ if(x.isIntersecting){ x.target.classList.add('in'); io.unobserve(x.target); } });
    },{rootMargin:'0px 0px -12% 0px',threshold:.12});
    document.querySelectorAll('.sec-head,.compare,.cards,.pillar,.ratio,.dial,.race,.desks,.hud').forEach(function(el,i){
      el.classList.add('reveal'); el.style.transitionDelay=(i%4)*70+'ms'; io.observe(el);
    });
  }
})();

/* ================= amplitude: words, tilt, magnetic, aura, scroll ================= */
(function(){
  var root=document.documentElement;

  /* scroll progress + section drift */
  var prog=document.createElement('div'); prog.className='progress'; document.body.appendChild(prog);
  var secs=[].slice.call(document.querySelectorAll('section'));
  function onScroll(){
    var max=Math.max(1,document.documentElement.scrollHeight-window.innerHeight);
    var p=Math.min(1,Math.max(0,window.scrollY/max));
    root.style.setProperty('--prog',p.toFixed(4));
    root.style.setProperty('--sy',p.toFixed(4));
    secs.forEach(function(s){
      var r=s.getBoundingClientRect(), vh=window.innerHeight;
      var t=Math.max(-1,Math.min(1,(r.top+r.height/2-vh/2)/(vh*0.9)));
      var h=s.querySelector('.sec-h');
      if(h) h.style.transform='translate3d(0,'+(t*-26).toFixed(1)+'px,0)';
      s.style.opacity=String(1-Math.max(0,Math.abs(t)-0.55)*0.9);
    });
  }
  addEventListener('scroll',onScroll,{passive:true}); addEventListener('resize',onScroll); onScroll();

  /* word reveal for display type */
  function split(el){
    if(!el || el.dataset.split) return;
    var words=el.textContent.trim().split(/\s+/);
    el.textContent='';
    words.forEach(function(w,i){
      var s=document.createElement('span'); s.className='word';
      var it=document.createElement('i'); it.textContent=w;
      it.style.transitionDelay=(i*45)+'ms';
      s.appendChild(it); el.appendChild(s);
      el.appendChild(document.createTextNode(' '));
    });
    el.dataset.split='1';
  }
  document.querySelectorAll('h1,.sec-h,.closing').forEach(split);
  if('IntersectionObserver' in window){
    var io=new IntersectionObserver(function(en){
      en.forEach(function(x){ if(x.isIntersecting){ x.target.classList.add('in'); io.unobserve(x.target); } });
    },{threshold:.15});
    document.querySelectorAll('h1,.sec-h,.closing').forEach(function(el){ io.observe(el); });
  } else {
    document.querySelectorAll('h1,.sec-h,.closing').forEach(function(el){ el.classList.add('in'); });
  }
  setTimeout(function(){
    document.querySelectorAll('h1,.sec-h,.closing').forEach(function(el){ el.classList.add('in'); });
  },1100);

  /* cursor aura + magnetic buttons */
  var aura=document.createElement('div'); aura.className='aura'; document.body.appendChild(aura);
  var ax=innerWidth/2, ay=innerHeight/2, tx=ax, ty=ay;
  addEventListener('pointermove',function(e){
    tx=e.clientX; ty=e.clientY;
    [].forEach.call(document.querySelectorAll('.btn,.nav-cta'),function(b){
      var r=b.getBoundingClientRect();
      var dx=e.clientX-(r.left+r.width/2), dy=e.clientY-(r.top+r.height/2);
      var d=Math.hypot(dx,dy);
      if(d<130){ b.style.transform='translate3d('+(dx*0.12)+'px,'+(dy*0.12)+'px,0)'; }
      else { b.style.transform=''; }
    });
  },{passive:true});
  (function loop(){
    ax+=(tx-ax)*0.12; ay+=(ty-ay)*0.12;
    aura.style.setProperty('--cx',ax.toFixed(1)+'px');
    aura.style.setProperty('--cy',ay.toFixed(1)+'px');
    requestAnimationFrame(loop);
  })();
})();

/* ================= depth: elements travel in Z on scroll ================= */
(function(){
  var els=[].slice.call(document.querySelectorAll('.card,.pillar,.stat,.dial,.race,.hud,.panel,.col,.ratio'));
  if(!els.length) return;
  function paint(){
    var vh=window.innerHeight;
    els.forEach(function(el){
      var r=el.getBoundingClientRect();
      if(r.bottom<-200||r.top>vh+200) return;
      var c=(r.top+r.height/2-vh/2)/vh;         /* -0.5 near top ... 0.5 near bottom */
      var z=Math.max(-1,Math.min(1,c));
      el.style.transform='perspective(1400px) translate3d(0,'+(z*14).toFixed(1)+'px,'+(z*-90).toFixed(1)+'px) rotateX('+(z*-3.2).toFixed(2)+'deg)';
      el.style.transformOrigin='50% 50%';
    });
  }
  var tick=false;
  addEventListener('scroll',function(){ if(!tick){ tick=true; requestAnimationFrame(function(){ paint(); tick=false; }); } },{passive:true});
  addEventListener('resize',paint); paint();
})();

/* ================= demo lightbox ================= */
(function(){
  var modal=document.getElementById('demoModal');
  if(!modal) return;
  var vid=document.getElementById('demoVideo');
  var lastFocus=null;
  function open(e){
    if(e) e.preventDefault();
    lastFocus=document.activeElement;
    modal.hidden=false; document.body.classList.add('demo-open');
    try{ vid.currentTime=0; var p=vid.play(); if(p&&p.catch) p.catch(function(){}); }catch(err){}
    var c=modal.querySelector('.demo-close'); if(c&&c.focus) c.focus();
  }
  function close(){
    modal.hidden=true; document.body.classList.remove('demo-open');
    try{ vid.pause(); }catch(err){}
    if(lastFocus&&lastFocus.focus) lastFocus.focus();
  }
  [].forEach.call(document.querySelectorAll('[data-demo]'),function(b){ b.addEventListener('click',open); });
  modal.addEventListener('click',function(e){ if(e.target.hasAttribute('data-close')) close(); });
  addEventListener('keydown',function(e){ if(e.key==='Escape'&&!modal.hidden) close(); });
})();
