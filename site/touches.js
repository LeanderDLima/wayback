// Small things on the page you can try, because the app does them too.
{
  const $ = id => document.getElementById(id), root = document.documentElement;
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;

  // Nine colours, the same ones as in the app.
  const inks = [...document.querySelectorAll('.inks button')], shots = document.querySelectorAll('.shot,.three img');
  inks.forEach(b => b.addEventListener('click', () => {
    const v = [1, 3, 5].map(i => parseInt(b.dataset.c.slice(i, i + 2), 16)), [r, g, bl] = v;
    const top = Math.max(...v), d = top - Math.min(...v), light = (r * 299 + g * 587 + bl * 114) / 1000;
    const hue = d && 60 * (top === r ? ((g - bl) / d + 6) % 6 : top === g ? (bl - r) / d + 2 : (r - g) / d + 4);
    root.style.setProperty('--red', b.dataset.c);
    root.style.setProperty('--on', light > 140 ? '#000' : '#fff');
    shots.forEach(i => i.style.filter = b === inks[0] ? '' : d ? `hue-rotate(${(hue > 40 && hue < 60 ? 66 : hue).toFixed()}deg)` + (hue > 40 && hue < 60 ? ' brightness(1.45)' : '') : 'grayscale(1)');
    $('hue').textContent = b.getAttribute('aria-label').toLowerCase();
    inks.forEach(x => x.setAttribute('aria-pressed', x === b));
    dispatchEvent(new CustomEvent('ink', { detail: v }));
  }));

  // Find the car and your ticket flies off, as in the app. You were parked here for as long as the page was open.
  const came = Date.now(); let slip = null;
  const ticket = over => {
    if (calm || !document.body.animate) return;
    slip?.remove();
    const now = new Date(), min = Math.floor((now - came) / 60000), at = over.getBoundingClientRect();
    slip = document.createElement('div'); slip.className = 'slip'; slip.setAttribute('aria-hidden', 'true');
    slip.innerHTML = `<div><b>WAYBACK</b><i></i></div><div><span>Stayed<b>${min ? min + ' min' : Math.max(1, Math.round((now - came) / 1000)) + ' s'}</b></span><span>Found<b>${now.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })}</b></span></div>`;
    document.body.append(slip);
    const w = slip.offsetWidth, h = slip.offsetHeight, y = Math.max(12, at.top - h - 16), me = slip;
    me.style.left = Math.min(innerWidth - w - 12, Math.max(12, at.left + at.width / 2 - w / 2)) + 'px'; me.style.top = y + 'px';
    me.animate([
      { transform: 'translateY(34px)', opacity: 0, easing: 'cubic-bezier(0,0,.2,1)' },
      { transform: 'none', opacity: 1, offset: .19 },
      { transform: 'none', opacity: 1, offset: .7, easing: 'ease-out' },
      { transform: 'translateY(12px) rotate(-1.5deg)', filter: 'blur(0)', opacity: 1, offset: .78, easing: 'cubic-bezier(.6,0,.9,.5)' },
      { transform: `translate(46px,${-(y + h + 60)}px) rotate(9deg)`, filter: 'blur(5px)', opacity: 1 },
    ], { duration: 2050, fill: 'both' }).onfinish = () => me.remove();
  };

  // Hold to end parking. Let go early and nothing happens, as in the app.
  const hold = $('hold'), says = hold.querySelector('b'), ask = says.textContent; let timer = 0, back = 0;
  const press = () => {
    if (timer || hold.classList.contains('done')) return;
    clearTimeout(back); says.textContent = 'Keep holding'; hold.classList.add('down');
    timer = setTimeout(() => {
      timer = 0; hold.classList.replace('down', 'done'); says.textContent = 'Found it.'; navigator.vibrate?.(60); ticket(hold);
      back = setTimeout(() => { hold.classList.remove('done'); says.textContent = ask; }, 1800);
    }, 900);
  };
  const letGo = () => {
    if (!timer) return;
    clearTimeout(timer); timer = 0; hold.classList.remove('down'); says.textContent = 'Still parked';
    back = setTimeout(() => { says.textContent = ask; }, 1200);
  };
  hold.addEventListener('pointerdown', e => { if (e.button === 0) press(); });
  for (const n of ['pointerup', 'pointerleave', 'pointercancel', 'blur']) hold.addEventListener(n, letGo);
  hold.addEventListener('keydown', e => { if (e.key === ' ' || e.key === 'Enter') { e.preventDefault(); press(); } });
  hold.addEventListener('keyup', letGo);
  hold.addEventListener('contextmenu', e => e.preventDefault());

  // The phone leans with the pointer, like the arrow does.
  const phone = document.querySelector('.phone .shot');
  if (!calm && matchMedia('(pointer:fine)').matches) {
    phone.style.transition = 'transform .25s ease-out';
    addEventListener('pointermove', e => { phone.style.transform = `perspective(1100px) rotateY(${((e.clientX / innerWidth - .5) * 12).toFixed(1)}deg) rotateX(${((.5 - e.clientY / innerHeight) * 9).toFixed(1)}deg)`; }, { passive: true });
  }

  // Look at a blurry photo and the real arrow gets just as unsure.
  const doubt = n => dispatchEvent(new CustomEvent('doubt', { detail: n })), figs = [...document.querySelectorAll('.three figure')], how = [0, .45, 1];
  figs.forEach((f, i) => { f.addEventListener('pointerenter', e => { if (e.pointerType === 'mouse') doubt(how[i]); }); f.addEventListener('pointerleave', e => { if (e.pointerType === 'mouse') doubt(0); }); });
  if (!calm && 'IntersectionObserver' in window && matchMedia('(max-width:700px)').matches) {
    const inView = new Set(), eye = new IntersectionObserver(seen => {
      seen.forEach(e => inView[e.isIntersecting ? 'add' : 'delete'](figs.indexOf(e.target)));
      doubt(inView.size ? how[Math.max(...inView)] : 0);
    }, { rootMargin: '-45% 0px -45% 0px' });
    figs.forEach(f => eye.observe(f));
  }

  // Steps are counted as you scroll past, because that is the walking you do here.
  const steps = $('steps'), all = +steps.textContent;
  if (!calm) {
    const count = () => { const p = Math.min(1, Math.max(0, (innerHeight * .96 - steps.getBoundingClientRect().top) / (innerHeight * .4))); steps.textContent = Math.round(all * p); };
    addEventListener('scroll', count, { passive: true }); count();
  }

  // Buzzing faster and faster, on phones that can.
  if (navigator.vibrate && matchMedia('(pointer:coarse)').matches) {
    $('buzz').hidden = false;
    $('buzz').addEventListener('click', () => navigator.vibrate([30, 420, 30, 300, 35, 200, 35, 130, 40, 80, 40, 50, 40, 40, 160]));
  }

  // The sign rolls to your spot, one letter at a time.
  const board = document.querySelector('.board');
  if (!calm && 'IntersectionObserver' in window) new IntersectionObserver((seen, eye) => {
    if (!seen[0].isIntersecting) return; eye.disconnect();
    board.querySelectorAll('dd').forEach((dd, n) => {
      const word = dd.textContent, born = performance.now();
      dd.setAttribute('aria-label', word);
      const roll = setInterval(() => {
        const set = Math.floor((performance.now() - born - 260 - n * 170) / 110);
        if (set >= word.length) { clearInterval(roll); dd.textContent = word; return; }
        dd.textContent = [...word].map((c, i) => i < set ? c : /\d/.test(c) ? Math.random() * 10 | 0 : 'BC'[Math.random() * 2 | 0]).join('');
      }, 60);
    });
  }, { threshold: .6 }).observe(board);

  // Say what happens next, and don't let an iPhone find out the hard way.
  const note = $('note');
  if (/iPhone|iPad/.test(navigator.userAgent)) note.textContent = "This one's Android only. Send it to a friend who has one.";
  $('car').addEventListener('click', () => { ticket($('car')); note.textContent = /Android/.test(navigator.userAgent) ? 'Found it. Open WAYBACK.apk from your downloads. Android will ask if you trust it.' : 'Found it. Now get WAYBACK.apk onto an Android phone.'; });

  // Leave the tab and it remembers where you left it.
  const name = document.title;
  document.addEventListener('visibilitychange', () => { document.title = document.hidden ? 'Still parked here' : name; });
}
