/* One background per document. Still scenes have no render loop. */
(() => {
  'use strict';
  const root = document.documentElement;
  const stage = document.querySelector('.ambient');
  if (!stage) return;
  const canvas = document.createElement('canvas');
  const ctx = canvas.getContext('2d');
  if (!ctx) return;
  stage.append(canvas);

  let theme, width, height, side, running = false, away = false;
  let frame = 0, timer = 0, resizeTimer = 0, phase = 0;
  const archive = document.body.classList.contains('archive-page');
  const small = matchMedia('(max-width: 740px)');
  const pick = n => Math.floor(Math.random() * n);

  // Paint the whole panorama only at setup or resize. The tile faces above it
  // occupy a small part of the screen and animate via transform and opacity.
  function panorama() {
    side = Math.round(Math.max(54, Math.min(144, Math.max(width, height) / 12)));
    const scale = Math.min(1, Math.sqrt(1800000 / (width * height)));
    canvas.width = Math.ceil(width * scale);
    canvas.height = Math.ceil(height * scale);
    ctx.scale(canvas.width / width, canvas.height / height);
    const plane = (points, start, end) => {
      const grad = ctx.createLinearGradient(width * .26, height, width * .88, 0);
      grad.addColorStop(0, start);
      grad.addColorStop(1, end);
      ctx.fillStyle = grad;
      ctx.beginPath();
      for (let i = 0; i < points.length; i += 2) ctx.lineTo(width * points[i], height * points[i + 1]);
      ctx.closePath();
      ctx.fill();
    };
    plane([0,.86, .88,0, 1,0, 1,.34, .2,1, 0,1], '#022f5755', '#0091ce54');
    plane([.08,0, .42,0, 1,.81, 1,1, .72,1], '#0559ba33', '#25d0df42');
    plane([.31,1, .75,0, .97,0, .63,1], '#00a5d338', '#42ffe522');
    plane([0,.9, 1,.37, 1,.56, .62,1, 0,1], '#000c1d99', '#021b3688');
    plane([.24,1, .63,.79, .88,1], '#0078be44', '#17dbdf38');
    // Deterministic shading keeps the checkerboard stable across motion changes.
    for (let x = 0; x < width; x += side) {
      for (let y = 0; y < height; y += side) {
        const seed = Math.sin((x / side + 1) * 31 + y / side * 17);
        ctx.globalAlpha = .018 + Math.abs(seed) ** 4 * .067;
        ctx.fillStyle = seed > 0 ? '#45daff' : '#000813';
        ctx.fillRect(x, y, side - 1, side - 1);
      }
    }
    ctx.globalAlpha = 1;
  }

  let faces = [];
  function clearFaces() {
    for (const face of faces) {
      face.getAnimations().forEach(a => a.cancel());
      face.remove();
    }
    faces = [];
  }

  function flip(x, y, axis, sign, delay, strength, duration) {
    const tile = document.createElement('i');
    tile.style.left = x * side + 'px';
    tile.style.top = y * side + 'px';
    tile.style.width = tile.style.height = side - 2 + 'px';
    const turn = angle => 'perspective(' + side * 3 + 'px) rotate' + axis + '(' + sign * angle + 'deg)';
    stage.append(tile);
    faces.push(tile);
    tile.animate([
      { transform:turn(0), opacity:0 },
      { transform:turn(36), opacity:strength * .55, offset:.18 },
      { transform:turn(90), opacity:strength, offset:.36 },
      { transform:turn(164), opacity:strength, offset:.55 },
      { transform:turn(180), opacity:strength * .66, offset:.68 },
      { transform:turn(180), opacity:0 }
    ], { duration, delay, easing:'ease-in-out' });
  }

  // The intro is a diagonal curtain. A tap replaces it or the idle pattern
  // with a small expanding diamond, never with a second layer of tiles.
  function cascade(mode = 'idle', px = 0, py = 0) {
    if (!running || !stage.animate) return;
    clearTimeout(timer);
    clearFaces();
    const cols = Math.ceil(width / side), rows = Math.ceil(height / side);
    const energy = archive ? .75 : 1;
    if (mode === 'intro') {
      const across = Math.min(cols, width > height ? 8 : 4);
      const down = Math.min(rows, Math.floor(24 / across));
      for (let i = 0; i < across; ++i) {
        for (let j = 0; j < down; ++j) {
          const x = Math.floor((i + .25 + .5 * (j % 2)) * cols / across);
          const y = Math.floor((j + .25 + .5 * (i % 2)) * rows / down);
          const delay = 760 * x / cols + 400 * y / rows;
          flip(x, y, (i+j)%2 ? 'Y' : 'X', 1, delay, energy * .35, 1040);
        }
      }
    } else if (mode === 'burst') {
      const cx = Math.floor(px / side), cy = Math.floor(py / side);
      for (let i = -3; i <= 3; ++i) {
        for (let j = -3; j <= 3; ++j) {
          const distance = Math.abs(i) + Math.abs(j);
          if (distance > 3 || !distance || cx+i < 0 || cx+i >= cols || cy+j < 0 || cy+j >= rows) continue;
          const horizontal = Math.abs(i) > Math.abs(j);
          flip(cx+i, cy+j, horizontal ? 'Y' : 'X', Math.sign(horizontal ? i : -j),
            (distance - 1) * 128, energy * (.60 - distance * .11), 940);
        }
      }
    } else {
      const dx = pick(2) ? 1 : -1, dy = pick(2) ? 1 : -1;
      const vertical = pick(2);
      const length = Math.min(6, vertical ? rows : cols);
      const span = Math.min(4, vertical ? cols : rows);
      const left = pick(cols - (vertical ? span : length) + 1);
      const top = pick(rows - (vertical ? length : span) + 1);
      const radius = pick(3) === 0;
      for (let i = 0; i < length; ++i) {
        for (let j = 0; j < span; ++j) {
          if ((i + j) % 2 && pick(4)) continue;
          const x = dx > 0 ? i : length - i - 1;
          const y = dy > 0 ? j : span - j - 1;
          const axis = (i + j) % 3 ? 'Y' : 'X';
          const delay = radius ? 240 * Math.hypot(i - length / 2, j - span / 2) : i * 158 + j * 93;
          flip(left + (vertical ? y : x), top + (vertical ? x : y), axis, axis === 'Y' ? dx : dy,
            delay, energy * (.17 + .12 * Math.random()), 1550);
        }
      }
    }
    timer = setTimeout(() => cascade(), 2750 + pick(800));
  }

  // Keep the fixed background inert. Only the unused surface of these
  // layout containers counts as background, never their child controls.
  const menus = [...document.querySelectorAll('.appearance-trigger,#menu-toggle')];
  const surface = [
    'html','body','main','.start','.hero','.hero__copy','.shortcuts','.tile-grid',
    '.archive-links','.identity-section','.identity-grid','#communities','.community-grid',
    '.elsewhere','.section-heading','#gallery','.toolbar','.discovery','.dashboard-actions',
    '.feed-info','.pagination-actions','.board-intro','.board-bar','#results','.board-grid',
    '.board-controls','.reset-grid','.pending-games',
    '.library-hero','.library-intro','.library-browser','.library-grid','.library-types',
    '#library-filters','.library-toolbar','.collection-heading','.library-pagination'
  ].join(',');
  const cursor = {x:0, y:0, active:false, amount:0, tx:0, ty:0};
  let press, pulse, marker, flash, hoverFrame = 0;
  function onSurface(e) {
    return running && e.target instanceof Element && e.target.matches(surface) &&
      !e.target.closest('a,button,label,dialog,[role=button],[contenteditable],.card,.board') &&
      e.clientX >= 0 && e.clientY >= 0 && e.clientX < width && e.clientY < height &&
      !menus.some(button => button.getAttribute('aria-expanded') === 'true');
  }
  function showTile() {
    hoverFrame = 0;
    if (!cursor.active) return;
    const left = Math.floor(cursor.tx / side) * side;
    const top = Math.floor(cursor.ty / side) * side;
    if (marker && marker.style.left === left + 'px' && marker.style.top === top + 'px') return;
    marker?.remove();
    marker = document.createElement('span');
    marker.className = 'tile-light';
    marker.style.cssText = 'left:'+left+'px;top:'+top+'px;width:'+(side-2)+'px;height:'+(side-2)+'px';
    stage.append(marker);
  }
  function leave() {
    cursor.active = false;
    cancelAnimationFrame(hoverFrame);
    hoverFrame = 0;
    marker?.remove();
    marker = null;
  }
  function cancelInput() {
    press = null;
    leave();
  }
  function move(e) {
    if (!running) return;
    if (press && (press.id !== e.pointerId || Math.hypot(e.clientX-press.x, e.clientY-press.y) > 9)) press = null;
    if (e.pointerType === 'touch' || e.buttons || !onSurface(e)) {
      if (cursor.active) leave();
      return;
    }
    cursor.tx = e.clientX;
    cursor.ty = e.clientY;
    if (!cursor.active && cursor.amount < .01) {
      cursor.x = cursor.tx;
      cursor.y = cursor.ty;
    }
    cursor.active = true;
    if (theme === 'metro' && !hoverFrame) hoverFrame = requestAnimationFrame(showTile);
  }
  function tap(x, y) {
    const metro = theme === 'metro';
    flash?.remove();
    flash = document.createElement('span');
    flash.className = metro ? 'tile-pulse' : 'silk-pulse';
    const size = metro ? side - 2 : Math.min(440, Math.max(245, width * .34));
    flash.style.width = flash.style.height = size + 'px';
    flash.style.left = (metro ? Math.floor(x/side)*side : x-size/2) + 'px';
    flash.style.top = (metro ? Math.floor(y/side)*side : y-size/2) + 'px';
    stage.append(flash);
    flash.onanimationend = e => {
      if (e.target === flash && !e.pseudoElement) flash.remove();
    };
    if (metro) cascade('burst', x, y);
    else pulse = {x:x/width, y:y/height, born:performance.now()};
  }
  const passive = {passive:true};
  document.addEventListener('pointermove', move, passive);
  document.addEventListener('pointerdown', e => {
    press = e.isPrimary && e.button === 0 && onSurface(e)
      ? {id:e.pointerId, x:e.clientX, y:e.clientY, at:e.timeStamp} : null;
  }, passive);
  document.addEventListener('pointerup', e => {
    const start = press;
    press = null;
    if (!start || start.id !== e.pointerId || e.button !== 0 || e.timeStamp - start.at > 600 ||
        Math.hypot(e.clientX-start.x, e.clientY-start.y) > 9 || !onSurface(e)) return;
    tap(e.clientX, e.clientY);
  }, passive);
  document.addEventListener('pointercancel', cancelInput, passive);
  document.addEventListener('pointerout', e => { if (!e.relatedTarget) cancelInput(); }, passive);
  window.addEventListener('blur', cancelInput);
  window.addEventListener('scroll', cancelInput, passive);

  // Moving edge and fold curves. Different frequencies move their crests,
  // widths and crossings independently, including at the ends of the viewport.
  const steps = 96;
  const drift = .40; // phase seconds per wall second, independent of paint rate
  const introDuration = 2100;
  let intro = false, opening = 0;
  function ease(value) {
    const f = Math.min(1, Math.max(0, value));
    return f * f * (3 - 2 * f);
  }
  const edge = new Float32Array(steps + 1), fold = new Float32Array(steps + 1);
  const bands = archive ? [1,.58,.31,.12,.035] : [1,.78,.60,.44,.31,.20,.12,.06,.025];
  const lines = archive ? [0,.18,.48,.9] : [0,.13,.34,.62,.94,1.15];
  let colors;
  function silk() {
    const scale = Math.min(1, Math.sqrt(1600000 / (width * height)));
    canvas.width = Math.ceil(width * scale);
    canvas.height = Math.ceil(height * scale);
    colors = archive ? ["#978fff","#76bdff","#ffcf8e"] : [
      ['#8daaff','#9181ec','#94a8ff','#d8ecff'],
      ['#d1ecff','#57a7fa','#7a99ff','#b389fc'],
      ['#ffdf9b','#ecbb85','#fff2cc','#ffc276']
    ].map(stops => {
      const g = ctx.createLinearGradient(0,0,canvas.width,0);
      stops.forEach((color,i) => g.addColorStop(i / 3, color + (i === 0 ? "a8" : i === 1 ? "cc" : "ff")));
      return g;
    });
    paint(performance.now());
  }
  function paint(now) {
    const w = canvas.width, h = canvas.height;
    const t = phase;
    ctx.clearRect(0,0,w,h);
    const {sin, cos} = Math;
    const span = small.matches ? 4.2 : 6.8;
    const aspect = width / height;
    const open = intro ? Math.max(0, now - opening) / introDuration : 1;
    const age = pulse ? Math.max(0, now - pulse.born) / 1900 : 1;
    if (age >= 1) pulse = null;
    if (open >= 1) intro = false;
    if (cursor.amount > .001) {
      const radius = Math.min(205, width * .29) * w / width;
      const px = cursor.x * w / width, py = cursor.y * h / height;
      const glow = ctx.createRadialGradient(px,py,0,px,py,radius);
      glow.addColorStop(0,'#fff6d865');
      glow.addColorStop(.16,'#eddaff40');
      glow.addColorStop(.54,'#9ebcff1c');
      glow.addColorStop(1,'#86acff00');
      ctx.fillStyle = glow;
      ctx.globalAlpha = cursor.amount;
      ctx.fillRect(px-radius,py-radius,radius*2,radius*2);
      ctx.globalAlpha = 1;
    }
    for (let k = 0; k < 3; ++k) {
      const crest = t * (.45 + .08 * k) + 2.1 * k;
      const motion = sin(.31 * t + k);
      for (let i = 0; i <= steps; ++i) {
        const u = i / steps;
        const x = u * span;
        const bend = .65 * sin(x * .8 - crest) + .36 * motion;
        let y = .43 + .04 * k + .15 * sin(x + .48 * k + bend + .55 * sin(crest))
          + .040 * sin(1.55*x - crest) + .030 * cos(.77*x + t*.48);
        // Pull the nearby crests gently toward the pointer. A tap sends
        // a damped pair of traveling waves out along the folded surface.
        if (cursor.amount > .001) {
          const dx = (u * width - cursor.x) / Math.min(width*.24, 220);
          const dy = cursor.y / height - y;
          y += cursor.amount * .35 * dy * Math.exp(-dx*dx - 6*dy*dy);
        }
        if (pulse) {
          const dx = (u - pulse.x) * aspect;
          const d = Math.sqrt(dx*dx + .028*(y - pulse.y)**2) - age * .82;
          y += .054 * sin(24*d - .38*k) * Math.exp(-24*d*d) * ease(age*10) * (1-ease(age));
        }
        const spread = intro ? ease((open - u*.27 - k*.04)/.65) : 1;
        y = .49 + (y - .49) * spread;
        edge[i] = h * y;
        fold[i] = h * spread * ((.16 + k*.017) * cos(x*.79 + crest*.67 + .9*k) +
          .067 * sin(x*1.46 - t*.4) + .04 * motion);
      }
      const trace = (ratio, reverse) => {
        const dir = reverse ? -1 : 1;
        for (let i = reverse ? steps : 0; i >= 0 && i <= steps; i += dir) {
          ctx.lineTo(w * i / steps, edge[i] + fold[i] * ratio);
        }
      };
      ctx.fillStyle = ctx.strokeStyle = colors[k];
      const intensity = (archive ? .57 : .94) * (k === 2 ? .62 : 1)
        * (intro ? ease(open * 3.1 - .17*k) : 1);
      // A stack of narrow translucent bands builds the bright lip without
      // full-canvas blur, pixel readback, or a second drawing surface.
      for (const reach of bands) {
        ctx.beginPath();
        trace(-reach*.08, false);
        trace(reach, true);
        ctx.closePath();
        ctx.globalAlpha = intensity * (archive ? .104 : .042 + .044 * (1-reach));
        ctx.fill();
      }
      for (const r of lines) {
        ctx.beginPath();
        trace(r, false);
        ctx.globalAlpha = intensity * (r === 0 ? .68 : .23 - .11*r);
        ctx.lineWidth = r === 0 ? 1.25 : .68;
        ctx.stroke();
      }
    }
    ctx.globalAlpha = 1;
  }

  let previous = null, due = 0, slowUntil = 0, first = true;
  function ripple(now) {
    if (!running) return;
    // Keep a running deadline to avoid alternating long and short paints
    // when the display refresh rate isn't divisible by the wave cadence.
    if (now < due - 1) {
      frame = requestAnimationFrame(ripple);
      return;
    }
    const elapsed = previous === null ? 0 : Math.min(80, Math.max(0, now - previous));
    previous = now;
    phase += elapsed * drift / 1000;
    const follow = 1 - Math.exp(-elapsed / 110);
    cursor.x += (cursor.tx - cursor.x) * follow;
    cursor.y += (cursor.ty - cursor.y) * follow;
    cursor.amount += (Number(cursor.active) - cursor.amount) * (1 - Math.exp(-elapsed / 210));
    const start = performance.now();
    paint(now);
    const cost = performance.now() - start;
    if (cost > 10 || elapsed > 68) slowUntil = now + 1200;
    const responding = pulse || intro || Math.abs(Number(cursor.active) - cursor.amount) > .04 ||
      (cursor.active && Math.abs(cursor.tx - cursor.x) + Math.abs(cursor.ty - cursor.y) > 2);
    const fps = now < slowUntil ? 20 : responding && !archive ? 60 : 30;
    const interval = 1000 / fps;
    due = due && now - due < interval * .6 ? due + interval : now + interval;
    // Sleep through excess refreshes. A late frame never triggers a catch-up loop.
    const wait = due - performance.now() - 12;
    if (wait > 5) timer = setTimeout(() => { frame = requestAnimationFrame(ripple); }, wait);
    else frame = requestAnimationFrame(ripple);
  }
  function stop() {
    const clean = running && theme === 'fluent' && (intro || pulse || cursor.amount > .001);
    running = false;
    previous = null;
    due = slowUntil = 0;
    cancelAnimationFrame(frame);
    clearTimeout(timer);
    clearFaces();
    cancelInput();
    flash?.remove();
    pulse = flash = null;
    cursor.amount = 0;
    intro = false;
    canvas.getAnimations().forEach(a => a.cancel());
    if (clean) paint(performance.now());
    stage.dataset.running = 'false';
  }
  function sync() {
    const w = stage.clientWidth, h = stage.clientHeight;
    if (away || document.hidden || !w || !h) return stop();
    const blocked = root.dataset.still === 'true' || document.querySelector('dialog[open]');
    const start = first && !blocked;
    first = false;
    if (theme !== root.dataset.theme || w !== width || h !== height) {
      stop();
      theme = root.dataset.theme;
      width = w;
      height = h;
      intro = start && theme === 'fluent';
      opening = performance.now();
      if (theme === 'metro') panorama();
      else silk();
    }
    if (blocked) return stop();
    if (running) return;
    running = true;
    stage.dataset.running = 'true';
    if (theme === 'metro') {
      if (start) canvas.animate?.([{opacity:0}, {opacity:1}], {duration:1350, easing:'ease-out'});
      cascade(start ? 'intro' : 'idle');
    } else frame = requestAnimationFrame(ripple);
  }
  new MutationObserver(sync).observe(root, {attributes:true, attributeFilter:['data-theme','data-still']});
  const dialogs = new MutationObserver(sync);
  document.querySelectorAll('dialog').forEach(d => dialogs.observe(d, {attributes:true, attributeFilter:['open']}));
  document.addEventListener('lk:dialog', sync);
  document.addEventListener('visibilitychange', sync);
  window.addEventListener('pagehide', () => { away = true; clearTimeout(resizeTimer); stop(); });
  window.addEventListener('pageshow', () => { away = false; sync(); });
  window.addEventListener('resize', () => {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(sync, 130);
  });
  sync();
})();
