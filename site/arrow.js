// The instrument from the app, running on this page. The download button is the car.
{
  const $ = id => document.getElementById(id), root = document.documentElement, body = document.body;
  const dial = $('dial'), ring = $('ring'), haloC = $('glow'), corner = $('corner'), glc = $('gl'), car = $('car'), tag = $('tag'), carIcon = dial.querySelector('svg');
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
  let RED = [1, .176, .165], TINT = '255,45,42';
  const BOX = 400, TAU = Math.PI * 2, rad = d => d * Math.PI / 180;
  const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v)), mix = (a, b, t) => a + (b - a) * t;
  const turn = (a, b) => ((b - a) % 360 + 540) % 360 - 180;
  const spring = (v, k, z) => ({ v, d: 0, to(goal, dt) { this.d += (k * k * (goal - this.v) - 2 * z * k * this.d) * dt; return this.v += this.d * dt; } });

  // ---- one shape that can be an arrow or a tile: distance from the middle in 120 directions ----
  const N = 120, K = 12, RINGS = [0, .12, .26, .40, .54, .67, .78, .86, .91, .95, .98, 1];
  const S = [], C = []; for (let i = 0; i < N; i++) { S.push(Math.sin(TAU * i / N)); C.push(Math.cos(TAU * i / N)); }
  const outline = corners => {
    const p = [];
    corners.forEach((v, i) => {
      const go = o => { const d = Math.hypot(o[0] - v[0], o[1] - v[1]), k = Math.min(v[2], d * .48) / d; return [v[0] + (o[0] - v[0]) * k, v[1] + (o[1] - v[1]) * k]; };
      const a = go(corners.at(i - 1)), b = go(corners[(i + 1) % corners.length]);
      for (let s = 0; s <= 16; s++) { const t = s / 16, u = 1 - t; p.push([0, 1].map(j => u * u * a[j] + 2 * u * t * v[j] + t * t * b[j])); }
    });
    return S.map((dx, k) => {
      const dy = -C[k]; let best = 0;
      p.forEach(([x1, y1], i) => {
        const [x2, y2] = p[(i + 1) % p.length], ex = x2 - x1, ey = y2 - y1, den = dx * ey - dy * ex;
        if (Math.abs(den) < 1e-7) return;
        const t = (x1 * ey - y1 * ex) / den, s = (x1 * dy - y1 * dx) / den;
        if (t > best && s > -1e-4 && s < 1.0001) best = t;
      });
      return best;
    });
  };
  const ARROW = outline([[0, -1.04, .13], [.8, .74, .2], [0, .4, .22], [-.8, .74, .2]]);
  const TILE = S.map((s, i) => .6 / (Math.abs(s) ** 5 + Math.abs(C[i]) ** 5) ** .2);

  // ---- the solid, lit in linear light, the same sums as in the app ----
  const gl = glc.getContext('webgl', { alpha: true, antialias: true, premultipliedAlpha: true });
  let draw3 = () => {};
  if (gl) {
    const VS = `attribute vec3 p,n;varying vec3 P,M;void main(){P=p;M=n;float d=5.2/(5.2-p.z);gl_Position=vec4(p.x*d*.74,-p.y*d*.74,-p.z*.3,1.);}`;
    const FS = `precision highp float;varying vec3 P,M;uniform vec3 lamp,up,key,strip,made,tint;uniform float power;
      float st(float a,float b,float v){return smoothstep(a,b,v);}
      float floorLight(vec2 d){float q=1.+dot(d,d)/.85;return 1./(q*sqrt(q));}
      void main(){vec3 n=normalize(M);if(n.z<0.)n=-n;float c=max(.02,n.z);vec3 r=vec3(2.*c*n.x,2.*c*n.y,2.*c*c-1.);
        float f=.04+.96*pow(1.-c,5.);
        float white=.022+.085*(.5+.5*dot(n,up))+.72*max(0.,dot(n,key))+.05*max(0.,dot(n,strip));
        float mir=st(.70,.98,dot(r,key))*3.2+st(.88,.985,dot(r,strip))*7.+.25;
        vec3 L=lamp-P;float dd=dot(L,L);vec3 e=L/sqrt(dd);float hit=max(0.,dot(n,e));float fall=power*3.4/(.25+dd);
        float hl=sqrt(2.+2.*e.z),nh=clamp((dot(n,e)+c)/hl,0.,1.),lh=hl*.5,t=nh*nh*(.055-1.)+1.;
        float gleam=hit<=0.?0.:.055/(3.1416*t*t)*(.04+.96*pow(1.-lh,5.))/(4.*max(.08,lh*lh))*hit*fall;
        float bounce=floorLight(P.xy-lamp.xy)*power*(.10+.30*(1.-c));
        vec3 o=made*(vec3(white)+tint*(hit*fall*.62+bounce))+vec3(f*mir+gleam*.22)+tint*gleam*1.5;
        o=mix(o,.6+.4*(1.-1./(1.+(o-.6)/.4)),step(.6,o));
        gl_FragColor=vec4(pow(clamp(o,0.,1.),vec3(1./2.2)),1.);}`;
    const make = (t, s) => { const x = gl.createShader(t); gl.shaderSource(x, s); gl.compileShader(x); return x; };
    const pr = gl.createProgram(); gl.attachShader(pr, make(gl.VERTEX_SHADER, VS)); gl.attachShader(pr, make(gl.FRAGMENT_SHADER, FS)); gl.linkProgram(pr);
    if (gl.getProgramParameter(pr, gl.LINK_STATUS)) {
      gl.useProgram(pr); gl.enable(gl.DEPTH_TEST);
      const U = n => gl.getUniformLocation(pr, n), u = Object.fromEntries(['lamp', 'up', 'key', 'strip', 'made', 'tint', 'power'].map(n => [n, U(n)]));
      const idx = []; for (let r = 0; r < K - 1; r++) for (let a = 0; a < N; a++) { const b = (a + 1) % N, p = r * N + a, q = r * N + b; idx.push(p, p + N, q, q, p + N, q + N); }
      gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, gl.createBuffer()); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(idx), gl.STATIC_DRAW);
      const V = N * K, raw = new Float32Array(V * 3), out = new Float32Array(V * 6);
      gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer()); gl.bufferData(gl.ARRAY_BUFFER, out.byteLength, gl.DYNAMIC_DRAW);
      ['p', 'n'].forEach((n, i) => { const l = gl.getAttribLocation(pr, n); gl.enableVertexAttribArray(l); gl.vertexAttribPointer(l, 3, gl.FLOAT, false, 24, i * 12); });
      const axis = (x, y, t) => { const c = Math.cos(t), s = Math.sin(t), o = 1 - c; return [c + x * x * o, x * y * o, y * s, x * y * o, c + y * y * o, -x * s, -y * s, x * s, c]; };
      const mul = (a, b) => a.map((_, i) => { const r = (i / 3 | 0) * 3, k = i % 3; return a[r] * b[k] + a[r + 1] * b[k + 3] + a[r + 2] * b[k + 6]; });
      draw3 = s => {
        const a = rad(s.angle), tile = s.tile, sa = Math.sin(a), ca = Math.cos(a);
        for (let q = 0; q < K; q++) {
          const g = RINGS[q], e = g < .8 ? 1 : Math.sqrt(Math.max(0, 1 - ((g - .8) / .2) ** 2));
          const h = (1 - tile) * (.34 * (1 - g) + .13 * e) + tile * (.06 * (1 - g * g) + .16 * e);
          for (let i = 0; i < N; i++) {
            const r = mix(ARROW[i], TILE[i], tile), x = r * S[i] * g, y = -r * C[i] * g, o = (q * N + i) * 3, t = 1 - tile;
            const c2 = t < 1 ? Math.cos(a * t) : ca, s2 = t < 1 ? Math.sin(a * t) : sa;
            raw[o] = x * c2 - y * s2; raw[o + 1] = x * s2 + y * c2; raw[o + 2] = h;
          }
        }
        const m = mul(mul(axis(0, 1, s.leanX), axis(1, 0, s.leanY)), mul(axis(sa, -ca, s.bank), axis(ca, sa, s.nod)));
        for (let q = 0; q < K; q++) for (let i = 0; i < N; i++) {
          const v = q * N + i, l = (q * N + (i + N - 1) % N) * 3, r = (q * N + (i + 1) % N) * 3, n = (q ? v - N : v) * 3, o = (q < K - 1 ? v + N : v) * 3;
          let nx = 0, ny = 0, nz = 1;
          if (q) {
            const ax = raw[r] - raw[l], ay = raw[r + 1] - raw[l + 1], bx = raw[o] - raw[n], by = raw[o + 1] - raw[n + 1], bz = raw[o + 2] - raw[n + 2], az = raw[r + 2] - raw[l + 2];
            nx = ay * bz - az * by; ny = az * bx - ax * bz; nz = ax * by - ay * bx; if (nz < 0) { nx = -nx; ny = -ny; nz = -nz; }
            const d = Math.hypot(nx, ny, nz) || 1; nx /= d; ny /= d; nz /= d;
          }
          const w = v * 6, x = raw[v * 3], y = raw[v * 3 + 1], z = raw[v * 3 + 2];
          for (let j = 0; j < 3; j++) { out[w + j] = m[j * 3] * x + m[j * 3 + 1] * y + m[j * 3 + 2] * z; out[w + 3 + j] = m[j * 3] * nx + m[j * 3 + 1] * ny + m[j * 3 + 2] * nz; }
        }
        // White lamps that stay in the room while you move, so their reflections slide.
        const room = (az, hi) => { const k = rad(az - s.heading), f = Math.sqrt(1 - hi * hi), v = [Math.sin(k) * f + s.leanX * .9, -Math.cos(k) * f - s.leanY * .9, hi], d = Math.hypot(...v); return v.map(x => x / d); };
        const lin = v => v.map(x => x ** 2.2), red = lin(RED), made = lin([.95, .95, .96]).map((v, i) => mix(v * .92, red[i] * .92, s.tile));
        gl.viewport(0, 0, glc.width, glc.height); gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
        gl.uniform3f(u.lamp, sa * 1.95 * (1 - tile), -ca * 1.95 * (1 - tile), .6 + .9 * tile);
        gl.uniform3fv(u.up, [0, 0, 1]); gl.uniform3fv(u.key, room(-46, .7)); gl.uniform3fv(u.strip, room(126, .62));
        gl.uniform3fv(u.made, made); gl.uniform3fv(u.tint, red); gl.uniform1f(u.power, s.light);
        gl.bufferSubData(gl.ARRAY_BUFFER, 0, out); gl.drawElements(gl.TRIANGLES, idx.length, gl.UNSIGNED_SHORT, 0);
      };
    }
  }

  // ---- the dial ----
  // Glow and shadow are painted once and then only moved, so a frame costs very little.
  const g = ring.getContext('2d'), hg = haloC.getContext('2d'), R = 180, rgba = (a, c = TINT) => `rgba(${c},${clamp(a)})`;
  const sprite = (n, f) => { const c = document.createElement('canvas'); c.width = c.height = n; f(c.getContext('2d'), n); return c; };
  let poolS; const paint = () => { poolS = sprite(256, (c, n) => { const q = c.createRadialGradient(n / 2, n / 2, 0, n / 2, n / 2, n / 2); for (let i = 0; i <= 12; i++) { const d = i / 12 * 3.2; q.addColorStop(i / 12, rgba((1 + d * d / .9) ** -1.5 * (1 - i / 12))); } c.fillStyle = q; c.fillRect(0, 0, n, n); }); };
  paint();
  const shade = sprite(320, (c, n) => { c.shadowColor = '#000'; c.shadowBlur = 24; c.shadowOffsetX = 1000; c.beginPath(); for (let i = 0; i < N; i++) c.lineTo(n / 2 + ARROW[i] * 88 * S[i] - 1000, n / 2 - ARROW[i] * 88 * C[i]); c.fill(); });
  const draw2 = s => {
    const k = ring.width / 460, small = s.dock; // in the corner the dial is tiny, so it drops its numbers
    g.setTransform(k, 0, 0, k, 230 * k, 230 * k); g.clearRect(-230, -230, 460, 460);
    const a = rad(s.angle - 90), bx = Math.cos(a), by = Math.sin(a), out = 1 - s.home, glow = s.light * (1 - .65 * small);
    const pool = (x, y, r, p, c = g) => { c.globalAlpha = clamp(p); c.drawImage(poolS, x - r, y - r, r * 2, r * 2); c.globalAlpha = 1; };
    const hk = haloC.width / 800; hg.setTransform(hk, 0, 0, hk, 400 * hk, 400 * hk); hg.clearRect(-400, -400, 800, 800);
    if (small < .9) pool(bx * (R + 15) * out, by * (R + 15) * out, 205, .62 * glow, hg);
    g.lineCap = 'round';
    const dim = 1 - .74 * s.home;
    for (let d = 0; d < 360; d += small > .5 ? 10 : 2) {
      const t = turn(s.heading, d), off = turn(s.angle, t), near = Math.exp(-((off / 9) ** 2)) * out, lit = Math.max(near * 1.15, (1 + (2 * Math.sin(rad(Math.abs(off)) / 2)) ** 2 / .3) ** -1.5 * .8 * out * s.light);
      const top = Math.exp(-((t / 46) ** 2)), main = d % 30 === 0, mid = d % 10 === 0, w = rad(t - 90), x = Math.cos(w), y = Math.sin(w), r1 = R - (main ? 19 : mid ? 11 : 6) * (1 + .6 * small), r2 = R + near * 17 * out;
      const al = ((main ? .8 : mid ? .38 : .17) + top * .25) * dim, m = clamp(lit);
      g.strokeStyle = `rgba(${RED.map(v => mix(255, v * 255, m) | 0)},${clamp(mix(al, 1, m))})`; g.lineWidth = (main ? 2.8 : mid ? 1.8 : 1.3) * (1 + near * .5 + small * 1.6);
      g.beginPath(); g.moveTo(x * r1, y * r1); g.lineTo(x * r2, y * r2); g.stroke();
    }
    g.textAlign = 'center'; g.textBaseline = 'middle';
    if (small < 1) for (let i = 0; i < 12; i++) {
      const t = rad(turn(s.heading, i * 30) - 90), q = i % 3 ? R - 36 : R - 42, l = i % 3 ? i * 30 : 'NESW'[i / 3];
      g.font = `${i % 3 ? 500 : 700} ${i % 3 ? 13 : i ? 24 : 29}px "Inter Tight",sans-serif`; g.fillStyle = `rgba(255,255,255,${(i % 3 ? .3 : i ? .9 : 1) * dim * (1 - small)})`;
      g.fillText(l, Math.cos(t) * q, Math.sin(t) * q + 1);
    }
    // the glass, and the light the car throws on it
    g.save(); g.beginPath(); g.arc(0, 0, R * .6, 0, TAU); g.clip();
    const gg = g.createRadialGradient(-s.leanX * 60, -90 - s.leanY * 60, 0, 0, 0, 190); gg.addColorStop(0, 'rgba(255,255,255,.10)'); gg.addColorStop(1, 'rgba(255,255,255,.02)'); g.fillStyle = gg; g.fillRect(-120, -120, 240, 240);
    pool(bx * 150 * out, by * 150 * out, 330, .55 * s.light);
    // the arrow's shadow, thrown away from the light
    if (s.home < .6) { g.save(); g.translate(-bx * 22, -by * 22); g.rotate(rad(s.angle)); g.globalAlpha = .9 * (1 - s.home); g.drawImage(shade, -160, -160); g.restore(); }
    g.restore();
    const rim = g.createLinearGradient(bx * 108, by * 108, -bx * 40, -by * 40); rim.addColorStop(0, rgba(s.light)); rim.addColorStop(1, 'rgba(255,255,255,.12)'); g.strokeStyle = rim; g.lineWidth = 2; g.beginPath(); g.arc(0, 0, R * .6, 0, TAU); g.stroke();
    // the thread from straight ahead to the car, which closes into a ring when you get there
    const thread = turn(0, s.angle), from = -90, half = 180 * s.home;
    if (s.home > .01) { g.beginPath(); g.arc(0, 0, R + 15, rad(from - half), rad(from + half)); g.strokeStyle = rgba(.24 * s.home); g.lineWidth = 12; g.stroke(); g.strokeStyle = rgba(1); g.lineWidth = 4; g.stroke(); }
    if (out > .02) {
      g.beginPath(); g.arc(0, 0, R + 15, rad(-90), rad(-90 + thread), thread < 0); g.strokeStyle = rgba(.55 * out * s.light); g.lineWidth = 2.4; g.stroke();
      const x = bx * (R + 15), y = by * (R + 15); pool(x, y, 46, .9 * out * s.light);
      g.fillStyle = `rgba(${RED.map(v => mix(255, 225 + v * 30, s.light) | 0)},${out})`; g.beginPath(); g.arc(x, y, 5.5 * (1 + small), 0, TAU); g.fill();
      g.strokeStyle = `rgba(255,255,255,${out})`; g.lineWidth = 4.5; g.beginPath(); g.moveTo(0, -R - 6); g.lineTo(0, -R + 23); g.stroke();
    }
  };

  // Pick a colour further down the page and the light follows.
  addEventListener('ink', e => { const v = e.detail; RED = v.map(x => x / 255); TINT = v.join(); paint(); if (calm) requestAnimationFrame(step); });

  // ---- where the dial sits: in the opening, in the corner while you scroll, and home at the end ----
  // It is a real child of each place, so it scrolls with the page for free. Between places the browser animates
  // it on its own thread, at whatever rate the screen runs.
  const slots = { hero: $('slotHero'), end: $('slotEnd'), corner }, floors = [...document.querySelectorAll('[data-l]')];
  let place = null, last = 0, lastY = scrollY, lastAngle = null, swing = 0, fixed = calm, px = 0, py = 0, W, H, floor = '';
  const s = { angle: 180, heading: 18, tile: 0, home: 0, light: calm ? .85 : .2, dock: 0, leanX: 0, leanY: 0, bank: 0, nod: 0, haze: calm ? 0 : 1 };
  const bank = spring(0, 10, .34), nod = spring(0, 13, .3), homeS = spring(0, 6, 1), lx = spring(0, 5, 1), ly = spring(0, 5, 1), haze = spring(calm ? 0 : 1, 7, 1), dock = spring(0, 9, 1), far = spring(0, 10, 1);
  let hazeGoal = calm ? 0 : 1;
  const sharp = () => {
    const w = slots[place || 'hero'].clientWidth, d = Math.min(devicePixelRatio || 1, 3), small = place === 'corner';
    for (const [c, n, cap] of [[ring, 460, 1300], [glc, 280, 900]]) { const p = Math.round(Math.min(cap, n * w / BOX * d * (small ? 1.15 : 1))); if (c.width !== p) c.width = c.height = p; }
    if (haloC.width !== 320) haloC.width = haloC.height = 320;
  };
  const seat = () => { dial.style.transform = `scale(${slots[place].clientWidth / BOX})`; };
  const size = () => { W = innerWidth; H = innerHeight; if (place) { sharp(); seat(); } };
  const go = next => {
    const a = place && dial.getBoundingClientRect(), first = !place; place = next;
    slots[next].append(dial); seat(); corner.classList.toggle('on', next === 'corner');
    const b = dial.getBoundingClientRect();
    if (first || calm) return sharp();
    const k = slots[next].clientWidth / BOX, from = `translate(${a.left - b.left}px,${a.top - b.top}px) scale(${k * a.width / b.width})`;
    if (a.width < b.width) sharp(); // get crisp before growing, and after shrinking
    const f = dial.animate([{ transform: from }, { transform: `scale(${k})` }], { duration: 760, easing: 'cubic-bezier(.22,.9,.24,1)' });
    f.onfinish = sharp;
  };

  // ---- the words that get cut: the line follows your scroll, the letters answer when it reaches them ----
  const words = calm ? [] : [...document.querySelectorAll('.no li')].map(li => {
    const w = li.textContent; li.parentNode.classList.add('live');
    li.innerHTML = `<span class="sr">${w}</span><span aria-hidden="true">${[...w].map((c, i) => `<span class="l" data-c="${c}" style="--k:${i % 2 ? 1 : -1}">${c}</span>`).join('')}</span><span class="line"><i></i></span><b class="tip"></b>`;
    return { li, at: -1, letters: [...li.querySelectorAll('.l')], line: li.querySelector('i'), tip: li.querySelector('.tip') };
  });
  const cut = () => {
    for (const w of words) {
      const r = w.li.getBoundingClientRect(); if (r.top > H * 1.2 || r.bottom < -H * .2) continue;
      const p = clamp((H * .84 - (r.top + r.height / 2)) / (H * .27)); if (p === w.at) continue;
      w.at = p; w.line.style.transform = `translateX(${(p - 1) * 101}%)`;
      w.tip.style.transform = `translateX(${p * r.width}px)`; w.tip.style.opacity = p > 0 && p < 1 ? 1 : 0;
      w.letters.forEach((l, i) => l.classList.toggle('cut', p > (i + .45) / w.letters.length));
    }
  };

  const step = t => {
    const dt = Math.min(.034, last ? (t - last) / 1000 : .016); last = t;
    const hero = slots.hero.getBoundingClientRect(), end = slots.end.getBoundingClientRect();
    const next = end.top + end.height * .55 < H ? 'end' : hero.top + hero.height * .62 > 0 ? 'hero' : 'corner';
    if (next !== place) go(next);
    const at = dial.getBoundingClientRect(), cx = at.left + at.width / 2, cy = at.top + at.height / 2;

    // The car's light also falls on the level numbers painted on the wall.
    const F = clamp(W * .36, 170, 540);
    for (const f of floors) {
      const r = f.getBoundingClientRect(); if (r.top > H || r.top + F < 0) continue;
      f.style.setProperty('--lx', (cx - (r.right - F * 1.09)).toFixed(0) + 'px'); f.style.setProperty('--ly', (cy - r.top + F * .07).toFixed(0) + 'px');
    }

    const c = car.getBoundingClientRect(), tx = c.left + c.width / 2, ty = c.top + c.height / 2;
    const want = Math.atan2(tx - cx, -(ty - cy)) / Math.PI * 180, home = place === 'end' && fixed;
    // Looking for the signal, the arrow wanders. Once it has it, it points, exactly.
    const aim = fixed ? want : want + Math.sin(t / 310) * 70 * s.haze;
    s.angle = (s.angle + turn(s.angle, aim) * (calm ? 1 : 1 - Math.exp(-dt * 13)) + 360) % 360;
    if (lastAngle !== null && dt) swing += (turn(lastAngle, s.angle) / dt - swing) * (dt / (.05 + dt)); lastAngle = s.angle;
    const walked = scrollY - lastY; lastY = scrollY; if (!calm) nod.d += clamp(walked * .035, -1.6, 1.6);
    if (calm) { s.home = +home; s.dock = +(place === 'corner'); s.haze = 0; }
    else {
      s.bank = bank.to(clamp(swing * .0034, -.5, .5), dt); s.nod = clamp(nod.to(0, dt), -.5, .5);
      s.leanX = lx.to(px * .3, dt); s.leanY = ly.to(-py * .3, dt); s.heading = 18 + Math.sin(t / 2600) * 7 + px * 14;
      s.home = clamp(homeS.to(+home, dt)); s.dock = clamp(dock.to(+(place === 'corner'), dt)); s.haze = clamp(haze.to(hazeGoal, dt));
    }
    s.tile = s.home; s.light = mix(.9, .25, s.haze);
    draw2(s); draw3(s);
    glc.style.filter = s.haze > .02 ? `blur(${(s.haze * 16).toFixed(1)}px)` : ''; carIcon.style.opacity = clamp((s.home - .45) / .5);

    cut();
    const metres = Math.max(0, Math.hypot(tx - cx, ty - cy) / 20), shown = Math.round(calm ? metres : far.to(metres, dt));
    const lvl = (floors.find(f => { const r = f.getBoundingClientRect(); return r.top < H * .6 && r.bottom > H * .6; }) || { dataset: {} }).dataset.l || '';
    if (shown !== step.was || lvl !== floor) { step.was = shown; floor = lvl; $('far').textContent = shown; tag.textContent = (lvl ? lvl + ' ' : '') + shown + 'm'; }
    if (!calm) requestAnimationFrame(step);
  };

  addEventListener('resize', () => { size(); if (calm) requestAnimationFrame(step); });
  let tilted = false;
  addEventListener('pointermove', e => { if (tilted && e.pointerType !== 'mouse') return; px = e.clientX / W * 2 - 1; py = e.clientY / H * 2 - 1; }, { passive: true });
  // On a phone you turn the phone. However you are holding it slowly becomes the middle. iPhones would have to ask first, so they don't.
  if (!calm && matchMedia('(pointer:coarse)').matches && window.DeviceOrientationEvent && !DeviceOrientationEvent.requestPermission) {
    let mb = null, mg = 0;
    addEventListener('deviceorientation', e => {
      if (e.beta === null || e.gamma === null || Math.abs(e.beta) > 80) return;
      if (mb === null) { mb = e.beta; mg = e.gamma; }
      mb += (e.beta - mb) * .008; mg += (e.gamma - mg) * .008; tilted = true;
      px = clamp((e.gamma - mg) / 22, -1, 1); py = clamp((e.beta - mb) / 22, -1, 1);
    }, { passive: true });
  }
  // The arrow is only as sure as the picture you are looking at.
  addEventListener('doubt', e => { if (fixed && !calm) hazeGoal = e.detail; });
  if (calm) addEventListener('scroll', () => requestAnimationFrame(step), { passive: true });
  dial.addEventListener('click', () => car.scrollIntoView({ block: 'center', behavior: calm ? 'auto' : 'smooth' }));
  size(); far.v = document.documentElement.scrollHeight / 20;
  requestAnimationFrame(step);

  // ---- getting a fix: the error shrinks, and the page comes into focus with it ----
  const say = $('state'), settled = say.textContent;
  const done = () => { fixed = true; hazeGoal = 0; body.classList.remove('lost'); say.textContent = settled; };
  if (!calm && scrollY < innerHeight / 2 && !(location.hash.length > 1)) {
    body.classList.add('lost'); say.textContent = 'Finding you';
    [[38, 15, 1], [21, 11, .75], [12, 7, .5], [7, 3, .25]].forEach(([m, b, h], i) => setTimeout(() => { say.textContent = `GPS ±${m} m`; root.style.setProperty('--b', b + 'px'); hazeGoal = h; }, 250 + i * 380));
    setTimeout(done, 1850);
  } else done();
}
