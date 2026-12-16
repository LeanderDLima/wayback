// The instrument from the app, running on this page. The download button is the car.
{
  const $ = id => document.getElementById(id), root = document.documentElement, body = document.body;
  const dial = $('dial'), ring = $('ring'), glc = $('gl'), car = $('car'), tag = $('tag'), carIcon = dial.querySelector('svg');
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
  const RED = [1, .176, .165], BOX = 400, TAU = Math.PI * 2, rad = d => d * Math.PI / 180;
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
  const g = ring.getContext('2d'), R = 180, rgba = (a, c = '255,45,42') => `rgba(${c},${clamp(a)})`;
  const draw2 = s => {
    const k = ring.width / 800, small = s.dock; // in the corner the dial is tiny, so it drops its numbers
    g.setTransform(k, 0, 0, k, 400 * k, 400 * k); g.clearRect(-400, -400, 800, 800);
    const a = rad(s.angle - 90), bx = Math.cos(a), by = Math.sin(a), out = 1 - s.home, glow = s.light * (1 - .65 * small);
    const pool = (x, y, r, p) => { const q = g.createRadialGradient(x, y, 0, x, y, r); for (let i = 0; i <= 10; i++) { const d = i / 10 * 3.2; q.addColorStop(i / 10, rgba(p * (1 + d * d / .9) ** -1.5 * (1 - i / 10))); } g.fillStyle = q; g.fillRect(x - r, y - r, r * 2, r * 2); };
    pool(bx * (R + 15) * out, by * (R + 15) * out, 205, .62 * glow);
    g.lineCap = 'round';
    const dim = 1 - .74 * s.home;
    for (let d = 0; d < 360; d += small > .5 ? 10 : 2) {
      const t = turn(s.heading, d), off = turn(s.angle, t), near = Math.exp(-((off / 9) ** 2)) * out, lit = Math.max(near * 1.15, (1 + (2 * Math.sin(rad(Math.abs(off)) / 2)) ** 2 / .3) ** -1.5 * .8 * out * s.light);
      const top = Math.exp(-((t / 46) ** 2)), main = d % 30 === 0, mid = d % 10 === 0, w = rad(t - 90), x = Math.cos(w), y = Math.sin(w), r1 = R - (main ? 19 : mid ? 11 : 6) * (1 + .6 * small), r2 = R + near * 17 * out;
      const al = ((main ? .8 : mid ? .38 : .17) + top * .25) * dim, m = clamp(lit);
      g.strokeStyle = `rgba(255,${mix(255, 45, m) | 0},${mix(255, 42, m) | 0},${clamp(mix(al, 1, m))})`; g.lineWidth = (main ? 2.8 : mid ? 1.8 : 1.3) * (1 + near * .5 + small * 1.6);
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
    if (s.home < .6) { g.shadowColor = `rgba(0,0,0,${.9 * (1 - s.home)})`; g.shadowBlur = 16 * k; g.shadowOffsetX = (2000 - bx * 22) * k; g.shadowOffsetY = -by * 22 * k; g.beginPath(); const t = rad(s.angle); for (let i = 0; i < N; i++) { const r = ARROW[i] * 88, x = r * S[i], y = -r * C[i]; g.lineTo(x * Math.cos(t) - y * Math.sin(t) - 2000, x * Math.sin(t) + y * Math.cos(t)); } g.fillStyle = '#000'; g.fill(); g.shadowColor = 'transparent'; }
    g.restore();
    const rim = g.createLinearGradient(bx * 108, by * 108, -bx * 40, -by * 40); rim.addColorStop(0, rgba(s.light, '255,98,95')); rim.addColorStop(1, 'rgba(255,255,255,.12)'); g.strokeStyle = rim; g.lineWidth = 2; g.beginPath(); g.arc(0, 0, R * .6, 0, TAU); g.stroke();
    // the thread from straight ahead to the car, which closes into a ring when you get there
    const thread = turn(0, s.angle), from = -90, half = 180 * s.home;
    if (s.home > .01) { g.beginPath(); g.arc(0, 0, R + 15, rad(from - half), rad(from + half)); g.strokeStyle = rgba(.24 * s.home); g.lineWidth = 12; g.stroke(); g.strokeStyle = rgba(1); g.lineWidth = 4; g.stroke(); }
    if (out > .02) {
      g.beginPath(); g.arc(0, 0, R + 15, rad(-90), rad(-90 + thread), thread < 0); g.strokeStyle = rgba(.55 * out * s.light); g.lineWidth = 2.4; g.stroke();
      const x = bx * (R + 15), y = by * (R + 15); pool(x, y, 46, .9 * out * s.light);
      g.fillStyle = `rgba(255,${mix(255, 226, s.light) | 0},${mix(255, 222, s.light) | 0},${out})`; g.beginPath(); g.arc(x, y, 5.5 * (1 + small), 0, TAU); g.fill();
      g.strokeStyle = `rgba(255,255,255,${out})`; g.lineWidth = 4.5; g.beginPath(); g.moveTo(0, -R - 6); g.lineTo(0, -R + 23); g.stroke();
    }
  };

  // ---- where the dial sits: in the opening, in the corner while you scroll, and home at the end ----
  const slots = { hero: $('slotHero'), end: $('slotEnd') };
  let place = null, from = null, when = 1, last = 0, lastY = scrollY, lastAngle = null, swing = 0, fixed = calm, px = 0, py = 0, W, H;
  const s = { angle: 180, heading: 18, tile: 0, home: 0, light: calm ? .85 : .2, dock: 0, leanX: 0, leanY: 0, bank: 0, nod: 0, haze: calm ? 0 : 1 };
  const bank = spring(0, 10, .34), nod = spring(0, 13, .3), homeS = spring(0, 6, 1), lx = spring(0, 5, 1), ly = spring(0, 5, 1), haze = spring(calm ? 0 : 1, 7, 1), dock = spring(0, 9, 1), far = spring(0, 10, 1);
  let hazeGoal = calm ? 0 : 1;
  const size = () => { W = innerWidth; H = innerHeight; const d = Math.min(devicePixelRatio || 1, 2.5); for (const [c, n] of [[ring, 800], [glc, 280]]) { const p = Math.round(n * Math.min(d, n === 800 ? 1.6 : 2.5)); if (c.width !== p) c.width = c.height = p; } };
  const rect = e => { const r = e.getBoundingClientRect(); return { x: r.left, y: r.top, s: r.width }; };
  const corner = () => { const n = W < 860 ? 80 : 120; return { x: W - n - 20, y: H - n - 46, s: n }; };

  const step = t => {
    const dt = Math.min(.034, last ? (t - last) / 1000 : .016); last = t;
    const hero = rect(slots.hero), end = rect(slots.end);
    const next = end.y + end.s * .55 < H ? 'end' : hero.y + hero.s * .62 > 0 ? 'hero' : 'corner';
    const spot = next === 'hero' ? hero : next === 'end' ? end : corner();
    if (next !== place) { from = place ? { ...cur } : spot; when = place && !calm ? 0 : 1; place = next; }
    when = Math.min(1, when + dt / .62);
    const e = 1 - (1 - when) ** 3; // leaves at once, settles softly, and follows the page exactly once it is there
    cur = { x: mix(from.x, spot.x, e), y: mix(from.y, spot.y, e), s: mix(from.s, spot.s, e) };
    const cx = cur.x + cur.s / 2, cy = cur.y + cur.s / 2;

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
    dial.style.transform = `translate(${cur.x}px,${cur.y}px) scale(${cur.s / BOX})`; dial.style.setProperty('--dock', s.dock);
    glc.style.filter = s.haze > .02 ? `blur(${(s.haze * 16).toFixed(1)}px)` : ''; carIcon.style.opacity = clamp((s.home - .45) / .5);

    const metres = Math.max(0, Math.hypot(tx - cx, ty - cy) / 20), shown = Math.round(calm ? metres : far.to(metres, dt));
    if ($('far').textContent !== String(shown)) { $('far').textContent = shown; tag.textContent = shown + ' m'; }
    tag.style.opacity = clamp(s.dock * 2 - 1); tag.style.left = cx - 48 + 'px'; tag.style.top = cur.y + cur.s + 14 + 'px';
    if (!calm) requestAnimationFrame(step);
  };
  let cur = { x: 0, y: 0, s: 1 };

  addEventListener('resize', () => { size(); if (calm) requestAnimationFrame(step); });
  addEventListener('pointermove', e => { px = e.clientX / W * 2 - 1; py = e.clientY / H * 2 - 1; }, { passive: true });
  if (calm) addEventListener('scroll', () => requestAnimationFrame(step), { passive: true });
  dial.addEventListener('click', () => car.scrollIntoView({ block: 'center', behavior: calm ? 'auto' : 'smooth' }));
  size(); dial.style.visibility = 'visible'; far.v = document.documentElement.scrollHeight / 20;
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
