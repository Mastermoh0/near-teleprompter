(() => {
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  // 1. Staggered reveal on scroll (never leaves content hidden if IO is unsupported)
  const reveals = Array.from(document.querySelectorAll('.reveal'));
  if (reducedMotion || !('IntersectionObserver' in window)) {
    reveals.forEach((el) => el.classList.add('is-visible'));
  } else {
    const io = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-visible');
            io.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.08, rootMargin: '0px 0px -24px 0px' }
    );
    reveals.forEach((el, idx) => {
      el.style.transitionDelay = `${Math.min((idx % 4) * 70, 210)}ms`;
      io.observe(el);
    });
  }

  // 2. Scroll-linked Zoom-Out Three-Phone Showcase (Apple HomeView zoom-scroll inspired)
  const zoomStage = document.querySelector('.zoom-stage');
  const phoneCenter = document.querySelector('[data-phone-center]');
  const phoneLeft = document.querySelector('[data-phone-left]');
  const phoneRight = document.querySelector('[data-phone-right]');

  function updateZoomStage() {
    if (reducedMotion || !zoomStage || !phoneCenter || window.innerWidth <= 960) {
      if (phoneCenter) phoneCenter.style.transform = '';
      if (phoneLeft) { phoneLeft.style.transform = ''; phoneLeft.style.opacity = ''; }
      if (phoneRight) { phoneRight.style.transform = ''; phoneRight.style.opacity = ''; }
      return;
    }
    const rect = zoomStage.getBoundingClientRect();
    const scrollable = Math.max(1, rect.height - window.innerHeight);
    const raw = Math.max(0, Math.min(1, -rect.top / scrollable));
    // Smooth cubic ease-out
    const t = 1 - Math.pow(1 - raw, 3);
    const centerScale = 1.16 - 0.16 * t;
    const centerY = -12 * t;
    const sideOffset = (1 - t) * 44;
    const sideScale = 0.9 + 0.06 * t;
    const sideOpacity = 0.35 + 0.65 * t;

    phoneCenter.style.transform = `translate3d(0, ${centerY.toFixed(1)}px, 0) scale(${centerScale.toFixed(3)})`;
    phoneLeft.style.transform = `translate3d(${sideOffset.toFixed(1)}px, 12px, 0) scale(${sideScale.toFixed(3)})`;
    phoneLeft.style.opacity = sideOpacity.toFixed(3);
    phoneRight.style.transform = `translate3d(${(-sideOffset).toFixed(1)}px, 12px, 0) scale(${sideScale.toFixed(3)})`;
    phoneRight.style.opacity = sideOpacity.toFixed(3);
  }

  let zoomTicking = false;
  window.addEventListener('scroll', () => {
    if (!zoomTicking) {
      zoomTicking = true;
      requestAnimationFrame(() => { updateZoomStage(); zoomTicking = false; });
    }
  }, { passive: true });
  window.addEventListener('resize', updateZoomStage);
  updateZoomStage();

  // 3. Split-Stage Sticky Screenshot Crossfade
  const chapters = Array.from(document.querySelectorAll('.feature-chapter'));
  const stageImg = document.getElementById('split-stage-img');
  if (chapters.length && stageImg && 'IntersectionObserver' in window) {
    chapters[0].classList.add('is-active');
    const stageObserver = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (!entry.isIntersecting) return;
          chapters.forEach((c) => c.classList.remove('is-active'));
          entry.target.classList.add('is-active');
          const nextSrc = entry.target.getAttribute('data-stage-img');
          const nextAlt = entry.target.getAttribute('data-stage-alt') || '';
          if (nextSrc && !stageImg.getAttribute('src').endsWith(nextSrc)) {
            stageImg.classList.add('fading');
            setTimeout(() => {
              stageImg.setAttribute('src', nextSrc);
              stageImg.setAttribute('alt', nextAlt);
              stageImg.classList.remove('fading');
            }, 140);
          }
        });
      },
      { rootMargin: '-30% 0px -50% 0px', threshold: 0.1 }
    );
    chapters.forEach((c) => stageObserver.observe(c));
  }

  // 4. One Live Thing: Interactive Teleprompter
  const scriptEl = document.getElementById('live-script');
  const paceEl = document.getElementById('live-pace');
  const paceValEl = document.getElementById('live-pace-val');
  const sizeEl = document.getElementById('live-size');
  const sizeValEl = document.getElementById('live-size-val');
  const eyelineEl = document.getElementById('live-eyeline');
  const mirrorEl = document.getElementById('live-mirror');
  const statsEl = document.getElementById('live-stats');
  const statusEl = document.getElementById('live-status');
  const playBtn = document.getElementById('live-play');
  const restartBtn = document.getElementById('live-restart');
  const viewportEl = document.getElementById('live-viewport');
  const bandEl = document.getElementById('live-band');
  const contentEl = document.getElementById('live-content');

  if (scriptEl && contentEl) {
    let playing = false;
    let offset = 0;
    let lastTime = 0;
    let rafId = 0;

    function countWords(text) {
      const trimmed = text.trim();
      return trimmed ? trimmed.split(/\s+/).length : 0;
    }

    function countSections(text) {
      return text.split('\n').filter((line) => {
        const t = line.trim();
        return (t.startsWith('#') && t.replace(/^#+/, '').trim().length > 0) ||
               (t.startsWith('[') && t.endsWith(']') && t.length > 2);
      }).length;
    }

    function maxOffset() {
      const lineHeight = Math.round(Number(sizeEl.value) * 1.45);
      // Scroll until the last line reaches the eye-line band at the top of the reader.
      return Math.max(0, contentEl.scrollHeight - lineHeight);
    }

    function applyTransform() {
      const flip = mirrorEl.checked ? 'scaleX(-1) ' : '';
      contentEl.style.transform = `${flip}translateY(${-offset}px)`;
    }

    function syncPreview() {
      const text = scriptEl.value;
      const pace = Number(paceEl.value);
      const size = Number(sizeEl.value);
      const words = countWords(text);
      const sections = countSections(text);
      const seconds = words > 0 ? Math.ceil((words * 60) / pace) : 0;
      const mins = Math.floor(seconds / 60);
      const secs = String(seconds % 60).padStart(2, '0');

      paceValEl.textContent = `${pace} wpm`;
      sizeValEl.textContent = `${size} px`;
      statsEl.textContent = sections > 0
        ? `${words} words · ~${mins}:${secs} · ${sections} sections`
        : `${words} words · ~${mins}:${secs}`;

      contentEl.textContent = text || 'Write a few words to preview Near…';
      contentEl.style.fontSize = `${size}px`;
      bandEl.style.height = `${Math.round(size * 1.45)}px`;
      bandEl.classList.toggle('hidden', !eyelineEl.checked);
      offset = Math.min(offset, maxOffset());
      applyTransform();
      updateStatus();
    }

    function updateStatus() {
      const pace = Number(paceEl.value);
      playBtn.textContent = playing ? 'Pause' : 'Play';
      statusEl.textContent = playing
        ? `Scrolling · ${pace} wpm`
        : offset >= maxOffset() && maxOffset() > 0
          ? 'End of script'
          : offset > 0
            ? `Paused · ${pace} wpm`
            : `Ready · ${pace} wpm`;
    }

    function tick(now) {
      if (!playing) return;
      if (lastTime > 0) {
        const dt = Math.min(0.1, (now - lastTime) / 1000);
        const words = Math.max(1, countWords(scriptEl.value));
        const pace = Number(paceEl.value);
        const limit = maxOffset();
        const pxPerSec = Math.max(28, (contentEl.scrollHeight * pace) / (words * 60));
        offset = Math.min(limit, offset + dt * pxPerSec);
        applyTransform();
        if (offset >= limit) {
          playing = false;
          updateStatus();
          return;
        }
      }
      lastTime = now;
      rafId = requestAnimationFrame(tick);
    }

    function togglePlay() {
      const limit = maxOffset();
      if (limit <= 0) return;
      if (playing) {
        playing = false;
        cancelAnimationFrame(rafId);
      } else {
        if (offset >= limit) offset = 0;
        playing = true;
        lastTime = 0;
        rafId = requestAnimationFrame(tick);
      }
      updateStatus();
    }

    playBtn.addEventListener('click', togglePlay);
    viewportEl.addEventListener('click', togglePlay);

    restartBtn.addEventListener('click', () => {
      playing = false;
      cancelAnimationFrame(rafId);
      offset = 0;
      applyTransform();
      updateStatus();
    });

    [scriptEl, paceEl, sizeEl, eyelineEl, mirrorEl].forEach((el) => {
      el.addEventListener('input', syncPreview);
      el.addEventListener('change', syncPreview);
    });

    syncPreview();
  }
})();
