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

  // Hold to end parking. Let go early and nothing happens, as in the app.
  const hold = $('hold'), says = hold.querySelector('b'), ask = says.textContent; let timer = 0, back = 0;
  const press = () => {
    if (timer || hold.classList.contains('done')) return;
    clearTimeout(back); says.textContent = 'Keep holding'; hold.classList.add('down');
    timer = setTimeout(() => {
      timer = 0; hold.classList.replace('down', 'done'); says.textContent = 'Found it.'; navigator.vibrate?.(60);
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
  $('car').addEventListener('click', () => { note.textContent = /Android/.test(navigator.userAgent) ? 'Found it. Open WAYBACK.apk from your downloads. Android will ask if you trust it.' : 'Found it. Now get WAYBACK.apk onto an Android phone.'; });

  // Leave the tab and it remembers where you left it.
  const name = document.title;
  document.addEventListener('visibilitychange', () => { document.title = document.hidden ? 'Still parked here' : name; });
}
