// PLANR website — small, dependency-free.
(function () {
  "use strict";

  var LAUNCH = new Date("2026-12-05T00:00:00+05:30").getTime();
  var PLAY_URL = "https://play.google.com/store/apps/details?id=com.exosynk.planr";
  var reduce = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var $ = function (id) { return document.getElementById(id); };

  // ---------- Theme toggle ----------
  var themeBtn = $("themeBtn");
  if (themeBtn) {
    themeBtn.addEventListener("click", function () {
      var root = document.documentElement;
      var current = root.dataset.theme ||
        (window.matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark");
      var next = current === "light" ? "dark" : "light";
      root.dataset.theme = next;
      try { localStorage.setItem("planr-theme", next); } catch (e) {}
    });
  }

  // ---------- Sticky header border ----------
  var header = document.querySelector(".site-header");
  var onScroll = function () { if (header) header.classList.toggle("scrolled", window.scrollY > 8); };
  window.addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  // ---------- Launch state + countdown ----------
  function setLaunched() {
    document.querySelectorAll(".play-link").forEach(function (a) {
      a.href = PLAY_URL; a.rel = "noopener";
    });
    document.querySelectorAll(".play-sub").forEach(function (el) { el.textContent = "Get it on"; });
    document.querySelectorAll(".play-cta").forEach(function (el) { el.textContent = "Get it on Google Play"; });
    document.querySelectorAll(".play-tag").forEach(function (el) { el.textContent = "Out now"; });
    var pill = $("launchPillText"); if (pill) pill.textContent = "Out now on Google Play";
    var cd = $("countdown"); if (cd) cd.hidden = true;
  }

  var cd = $("countdown");
  function pad(n) { return (n < 10 ? "0" : "") + n; }
  function tick() {
    var ms = LAUNCH - Date.now();
    if (ms <= 0) { setLaunched(); return false; }
    var s = Math.floor(ms / 1000);
    $("cd-d").textContent = pad(Math.floor(s / 86400));
    $("cd-h").textContent = pad(Math.floor((s % 86400) / 3600));
    $("cd-m").textContent = pad(Math.floor((s % 3600) / 60));
    $("cd-s").textContent = pad(s % 60);
    return true;
  }
  if (cd) {
    if (tick()) {
      cd.hidden = false;
      var timer = setInterval(function () { if (!tick()) clearInterval(timer); }, 1000);
    }
  }

  // ---------- Reveal on scroll ----------
  var reveals = document.querySelectorAll(".reveal");
  if ("IntersectionObserver" in window && !reduce) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) {
        if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.08 });
    reveals.forEach(function (el) { io.observe(el); });
  } else {
    reveals.forEach(function (el) { el.classList.add("in"); });
  }

  // ---------- Typing helper ----------
  function typeInto(el, text, speed, done) {
    if (reduce) { el.textContent = text; done && setTimeout(done, 300); return function () {}; }
    var i = 0, cancelled = false;
    el.textContent = "";
    (function step() {
      if (cancelled) return;
      el.textContent = text.slice(0, ++i);
      if (i < text.length) setTimeout(step, speed + Math.random() * 40);
      else done && setTimeout(done, 350);
    })();
    return function () { cancelled = true; };
  }

  // ---------- Smart input demo ----------
  var examples = [
    { text: "call to Parth at 9 am", type: "Reminder", when: "Today, 9:00 AM", xl: "Contact", x: "Parth", actions: ["📞 Call"] },
    { text: "wake me at 6:30 weekdays", type: "Alarm", when: "6:30 AM", xl: "Repeats", x: "Mon – Fri", actions: ["⏰ Alarm set"] },
    { text: "kal 9 baje parth ko call karna", type: "Reminder", when: "Tomorrow, 9:00 AM", xl: "Contact", x: "Parth", actions: ["📞 Call"] },
    { text: "har somvar meeting 10 baje", type: "Reminder", when: "Monday, 10:00 AM", xl: "Repeats", x: "Every week", actions: ["🔁 Weekly"] },
    { text: "note: gift ideas for mom", type: "Note", when: "No time", xl: "Title", x: "Gift ideas for mom", actions: ["📝 Saved to Notes"] }
  ];
  var demoTyped = $("demoTyped"), chips = $("demoChips"), actions = $("demoActions");
  if (demoTyped && chips) {
    var rows = document.querySelectorAll(".demo-row");
    var di = 0, cancelType = null, nextTimer = null, auto = true;

    examples.forEach(function (ex, i) {
      var b = document.createElement("button");
      b.type = "button"; b.textContent = ex.text;
      b.setAttribute("aria-pressed", "false");
      b.addEventListener("click", function () { auto = false; show(i); });
      chips.appendChild(b);
    });

    var show = function (i) {
      di = i;
      if (cancelType) cancelType();
      clearTimeout(nextTimer);
      var ex = examples[i];
      Array.prototype.forEach.call(chips.children, function (c, j) { c.setAttribute("aria-pressed", j === i ? "true" : "false"); });
      rows.forEach(function (r) { r.classList.remove("show"); });
      actions.classList.remove("show");
      cancelType = typeInto(demoTyped, ex.text, 55, function () {
        $("r-type").textContent = ex.type;
        $("r-when").textContent = ex.when;
        $("r-extra-l").textContent = ex.xl;
        $("r-extra").textContent = ex.x;
        actions.innerHTML = "";
        ex.actions.forEach(function (a) { var s = document.createElement("span"); s.textContent = a; actions.appendChild(s); });
        rows.forEach(function (r, k) { setTimeout(function () { r.classList.add("show"); }, k * 140); });
        setTimeout(function () { actions.classList.add("show"); }, rows.length * 140);
        if (auto && !reduce) nextTimer = setTimeout(function () { show((di + 1) % examples.length); }, 3600);
      });
    };

    // Start when visible.
    var started = false;
    var start = function () { if (!started) { started = true; show(0); } };
    if ("IntersectionObserver" in window) {
      var dio = new IntersectionObserver(function (e) { if (e[0].isIntersecting) { start(); dio.disconnect(); } });
      dio.observe(demoTyped);
    } else start();
  }
})();
