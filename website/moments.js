// "A day with PLANR": seven things to try, and the clock and sky that follow the reader through them.
// What the parts say and how they behave is taken from the app's own screens.

import { planBox } from './demo.js'
import { button, clock, h, icon, redraw, say, still, t, tick } from './parts.js'
import { parse, understood } from './parser.js'

const by = (id) => document.getElementById(id)

/** A line below something to try: what happened, and a way back. */
const done = (text, again, onclick) => h('p', { class: 'try-done' }, h('span', {}, text), again && h('button', { class: 'link', type: 'button', onclick, 'data-key': 'again' }, again))

// ── 06:30, the alarm ────────────────────────────────────────────────────

const SUMS = 3

function sum() {
  const n = (from, to) => from + Math.floor(Math.random() * (to - from))
  const [a, b] = Math.random() < 0.5 ? [n(12, 60), n(12, 60)] : [n(3, 13), n(3, 13)]
  return a > 12 || b > 12 ? { shown: `${a} + ${b}`, result: a + b } : { shown: `${a} × ${b}`, result: a * b }
}

function wake(root) {
  const FULL = { at: 'ringing', snoozes: 3, minute: 30, sums: false, asked: false }
  let s = { ...FULL }
  let timer
  const go = (change, heard) => { clearTimeout(timer); s = { ...s, ...change }; draw(); if (heard) say(heard) }
  const now = () => clock(6 + s.minute / 60)

  const stopped = () => go({ at: 'brief', asked: false }, 'Alarm stopped. Good morning.')
  const stop = (byKey) => {
    if (s.sums) return go({ at: 'sums', solved: 0, sum: sum(), wrong: false })
    if (s.asked || byKey) return stopped()
    go({ asked: true }, 'Tap again to stop')
    timer = setTimeout(() => go({ asked: false }), 5000)
  }
  const snooze = () => go({ at: 'snoozed', snoozes: s.snoozes - 1, asked: false }, 'Snoozed for 5 minutes')

  /** A large round key that can be tapped or dragged away, like the app's. */
  function key(name, title, hint, strong, onTap, onFar, id) {
    const dot = h('i', {}, icon(name))
    const under = h('small', {}, hint)
    const el = h('button', { class: `ring-key${strong ? ' strong' : ''}${id === 'stop' && s.asked ? ' asked' : ''}`, type: 'button', 'data-key': id }, dot, title + ' ', under)
    let from = null
    let far = false
    const move = (x, y) => { dot.style.transform = x || y ? `translate(${x}px, ${y}px)` : '' }
    el.addEventListener('pointerdown', (e) => { from = [e.clientX, e.clientY]; far = false; el.setPointerCapture(e.pointerId) })
    el.addEventListener('pointermove', (e) => {
      if (!from) return
      const [x, y] = [e.clientX - from[0], e.clientY - from[1]]
      far = Math.hypot(x, y) >= 90
      if (Math.hypot(x, y) > 24) { move(x, y); under.textContent = far ? `Let go to ${id}` : hint }
    })
    const end = (e) => { if (!from) return; from = null; move(0, 0); under.textContent = hint; if (far && e.type === 'pointerup') { dragged = true; onFar() } }
    let dragged = false
    el.addEventListener('pointerup', end)
    el.addEventListener('pointercancel', end)
    // A key or a screen reader needs only one action: nobody does that half asleep.
    el.addEventListener('click', (e) => { if (dragged) dragged = false; else onTap(e.detail === 0) })
    return el
  }

  const head = () => h('p', { class: 'ringing-kind' }, icon('alarm'), 'Alarm')
  const time = () => {
    const [digits, half] = now().split(' ')
    return h('p', { class: 'ringing-clock' }, digits, half && h('small', {}, ' ' + half))
  }

  const SCREENS = {
    ringing: () => [
      h('div', { class: 'ringing-mid' }, head(), time(), h('p', { class: 'ringing-name' }, 'Wake up')),
      h(
        'div', { class: 'ringing-keys' },
        key('stop', 'Stop', s.sums ? `Solve ${SUMS} sums` : s.asked ? 'Tap again to stop' : 'Tap twice or drag', s.snoozes === 0, stop, s.sums ? stop : stopped, 'stop'),
        s.snoozes > 0 && key('snooze', 'Snooze', `5 minutes, ${s.snoozes} left`, true, snooze, snooze, 'snooze'),
      ),
      h('button', { class: 'switch-row', type: 'button', role: 'switch', 'aria-checked': String(s.sums), 'data-key': 'sums', onclick: () => go({ sums: !s.sums, asked: false }) }, h('span', {}, 'Solve 3 sums to stop'), h('span', { class: 'switch' }, h('i', {}, icon('check')))),
    ],
    snoozed: () => [
      h('div', { class: 'ringing-mid' }, h('p', { class: 'ringing-kind' }, icon('snooze'), 'Snoozed'), time(), h('p', {}, `Rings again at ${clock(6 + (s.minute + 5) / 60)}`)),
      button('fill', 'Five minutes later', () => go({ at: 'ringing', minute: s.minute + 5 }, 'It rings again'), { 'data-key': 'later' }),
    ],
    sums: () => {
      const field = h('input', { class: 'field', type: 'text', inputmode: 'numeric', maxlength: '4', autocomplete: 'off', 'aria-label': `Your answer to ${s.sum.shown}`, 'data-key': 'answer' })
      return [h(
        'div', { class: 'ringing-mid' }, head(), h('p', { class: 'quiet' }, `Sum ${s.solved + 1} of ${SUMS}`), h('p', { class: 'sum' }, s.sum.shown),
        h('form', {
          class: 'sum-form', onsubmit: (e) => {
            e.preventDefault()
            if (Number(field.value) !== s.sum.result || !field.value) return go({ wrong: true }, 'Not quite. Try again.')
            if (s.solved + 1 === SUMS) return stopped()
            go({ solved: s.solved + 1, sum: sum(), wrong: false }, 'Right')
          },
        }, field, h('p', { class: 'error' }, s.wrong ? 'Not quite. Try again.' : ''), h('div', { class: 'pair' }, button('tonal', 'Back', () => go({ at: 'ringing' })), h('button', { class: 'btn btn-fill', type: 'submit' }, 'Check'))),
      )]
    },
    brief: () => [h(
      'div', { class: 'brief' }, h('p', { class: 'tab-title' }, 'Good morning'), h('p', { class: 'part' }, 'Your reminders'),
      h('div', { class: 'card rows' }, [['Call Maa', 9], ['Send invoice', 13]].map(([title, at], n) => {
        const yes = s['done' + n]
        return h('div', { class: `row timed lined${yes ? ' done' : ''}` }, h('span', { class: 'when' }, clock(at)), tick(title, !!yes, () => go({ ['done' + n]: !yes }), 'brief-' + n), h('span', { class: 'body' }, h('span', { class: 'name' }, title), yes && h('span', { class: 'detail' }, 'Done')))
      })),
      h('p', { class: 'part' }, 'Next alarm'),
      h('div', { class: 'card rows' }, h('div', { class: 'row' }, h('span', { class: 'tile plain' }, icon('alarm')), h('span', { class: 'body' }, h('span', { class: 'name' }, 'Wake up'), h('span', { class: 'detail' }, `Tomorrow at ${clock(6.5)}`)))),
      button('fill', 'Start my day', () => go({ ...FULL, done0: false, done1: false, sums: s.sums }, 'The alarm is set again'), { 'data-key': 'start' }),
    )],
  }
  const draw = () => {
    redraw(root, h('div', { class: 'ringing' + (t.is24Hour ? ' h24' : '') }, SCREENS[s.at]()))
    if (s.at === 'sums') root.querySelector('.field').focus({ preventScroll: true })
  }
  draw()
}

// ── 09:00, the notification ─────────────────────────────────────────────

function call(root) {
  let at = 9
  const draw = (said, again) => redraw(root, h(
    'div', { class: 'alert' + (again ? ' gone' : ''), inert: !!again },
    h('p', { class: 'alert-top' }, h('img', { src: 'icon.svg', width: '20', height: '20', alt: '' }), 'PLANR, now'),
    h('strong', {}, 'Call Maa'), h('p', {}, 'Reminder'),
    h('div', { class: 'alert-keys' },
      button('text', 'Call Maa', () => then('Your phone app opens with Maa’s number.', 'Back')),
      button('text', 'Done', () => then('Done, and off your day.', 'Show it again')),
      button('text', 'Snooze 10 min', () => { at += 1 / 6; then(`It comes back at ${clock(at)}.`, 'Skip ahead') })),
  ), said ? done(said, again, () => { draw(); root.querySelector('.btn').focus({ preventScroll: true }) }) : done('Try one of the three buttons.'))
  const then = (said, again) => { draw(said, again); say(said); root.querySelector('[data-key=again]').focus({ preventScroll: true }) }
  draw()
}

// ── 13:00, a message ────────────────────────────────────────────────────

function share(root) {
  const messages = ['Dentist on Friday at 4 pm', 'kal 9 baje maa ko call karna', 'Movie at 7 tonight']
  let picked = null
  const draw = (said) => {
    const box = picked !== null && !said && planBox(null, (r) => {
      const now = new Date()
      const text = `Added: ${r.title || r.typed}${r.at ? ', ' + t.at(r.at, r.allDay, now) : ''}`
      draw(text)
      say(text)
    }, messages[picked])
    redraw(root,
      h('div', { class: 'bubbles', role: 'group', 'aria-label': 'Messages from Asha' }, messages.map((m, n) => h('button', { class: 'bubble', type: 'button', 'aria-pressed': String(n === picked), 'data-key': 'message-' + n, onclick: () => { picked = n; draw(); say(understood(parse(m, new Date()), t, new Date())) } }, h('span', {}, m), icon('share')))),
      box && h('div', { class: 'card try-sheet' }, h('p', { class: 'sheet-top' }, 'Add to your day'), box.form),
      said ? done(said, 'Share another', () => { picked = null; draw() }) : !box && done('Share one of these to PLANR.'))
  }
  draw()
}

// ── 17:30, a list ───────────────────────────────────────────────────────

function shop(root) {
  const things = [['Milk', true], ['Rice, 5 kg', false], ['Batteries', false], ['Chai', false]]
  let colour = 'blue'
  const colours = [['none', 'No colour'], ['blue', 'Blue'], ['green', 'Green'], ['yellow', 'Yellow'], ['purple', 'Purple']]
  const draw = () => {
    const field = h('input', { type: 'text', maxlength: '60', autocomplete: 'off', enterkeyhint: 'done', placeholder: 'Add an item', 'aria-label': 'Add an item', 'data-key': 'item' })
    redraw(root,
      h('div', { class: `card shop${colour === 'none' ? '' : ' n-' + colour}` },
        h('p', { class: 'name' }, 'Shopping', icon('pin')),
        things.map((c, n) => h('button', { class: 'check', type: 'button', role: 'checkbox', 'aria-checked': String(c[1]), 'data-key': 'thing-' + n, onclick: () => { c[1] = !c[1]; draw() } }, icon(c[1] ? 'box-on' : 'box'), h('span', {}, c[0]))),
        h('form', { onsubmit: (e) => { e.preventDefault(); const text = field.value.trim(); if (text && things.length < 30) { things.push([text, false]); draw(); say(`${text} added`) } } }, icon('add'), field),
        h('small', {}, h('b', {}, `${things.filter(([, yes]) => yes).length} of ${things.length} done`))),
      h('div', { class: 'colours', role: 'group', 'aria-label': 'Colour of the note' }, colours.map(([id, name]) => h('button', { class: 'colour', type: 'button', 'aria-pressed': String(id === colour), 'aria-label': name, 'data-key': 'colour-' + id, onclick: () => { colour = id; draw() } }, h('i', { class: id === 'none' ? '' : 'n-' + id }, icon('check'))))))
  }
  draw()
}

// ── 18:15, a routine that notices ───────────────────────────────────────

function drive(root) {
  // What the routine notices is what the visitor switches here.
  const world = [
    { icon: 'car', name: 'Car Audio', yes: 'Connected', no: 'Not connected', is: false },
    { icon: 'charging', name: 'Charger', yes: 'Plugged in', no: 'Not plugged in', is: false },
  ]
  let all = false
  let runs = false
  let tried = false
  // Android leaves this switch to the person, so the routine can only ask: `asks` is what for.
  const wifi = { on: true, byRoutine: false, asks: null }

  function notice() {
    const now = all ? world.every((w) => w.is) : world.some((w) => w.is)
    if (now !== runs) {
      runs = now
      tried = true
      wifi.asks = now ? (wifi.on ? 'off' : null) : wifi.byRoutine ? 'on' : null
      say(`In the car ${now ? 'is running: sound on.' : 'has ended: the sound is silent again.'}${wifi.asks ? ` Wi-Fi waits for one tap from you.` : ''}`)
    }
    draw()
  }
  function tapWifi() {
    wifi.on = wifi.asks === 'on'
    wifi.byRoutine = !wifi.on
    wifi.asks = null
    draw()
    say(`Wi-Fi is ${wifi.on ? 'on' : 'off'}`)
  }
  const what = (name, tile, pic, detail, side) => h('div', { class: 'row' }, h('span', { class: 'tile ' + tile }, icon(pic)), h('span', { class: 'body' }, h('span', { class: 'name' }, name), h('span', { class: 'detail' }, detail)), side)
  const joined = (text, is) => h('button', { type: 'button', 'aria-pressed': String(all === is), 'data-key': 'joined-' + is, onclick: () => { all = is; notice() } }, text)

  function draw() {
    redraw(root,
      h('div', { class: 'quick' }, world.map((w, n) => h('button', {
        class: 'quick-tile' + (w.is ? ' on' : ''), type: 'button', role: 'switch', 'aria-checked': String(w.is), 'data-key': 'world-' + n, onclick: () => { w.is = !w.is; notice() },
      }, icon(w.icon), h('span', {}, h('b', {}, w.name), ' ', h('small', {}, w.is ? w.yes : w.no))))),
      h('div', { class: 'card routine' },
        h('div', { class: 'routine-top' }, h('span', { class: 'tile blue' }, icon('car')), h('div', {}, h('b', {}, 'In the car'),
          h('div', { class: 'detail' }, all ? 'Car Audio is connected and the charger is plugged in' : 'Car Audio connects, or you plug in the charger'),
          h('div', { class: 'detail' + (runs ? ' runs' : '') }, runs ? `Running since ${clock(18.25)}` : 'Not running'))),
        h('div', { class: 'joined', role: 'group', 'aria-label': 'How the two work together' }, joined('Any of these', false), joined('All of these', true))),
      h('div', { class: 'card rows' },
        what('Sound', 'green', 'volume', 'By itself', h('b', {}, runs ? 'On' : 'Silent')),
        what('Wi-Fi', 'purple', 'wifi', 'One tap from you', wifi.asks
          ? button('tonal', `Tap to turn ${wifi.asks}`, tapWifi, { 'data-key': 'wifi', 'aria-label': `Tap to turn ${wifi.asks} Wi-Fi` })
          : h('b', {}, wifi.on ? 'On' : 'Off'))),
      done(runs ? 'When it ends, both go back.' : !tried ? 'Connect the car, or plug the charger in.' : wifi.asks ? 'One tap more, and all is as before.' : 'Everything is as it was before.'))
  }
  draw()
}

// ── 20:00, suggestions ──────────────────────────────────────────────────

function ideas(root) {
  const all = [
    { icon: 'reminder', tile: 'blue', kind: 'New reminder', title: 'Buy a cake', more: () => `Tomorrow at ${clock(10)}, in Home`, yes: 'Added to tomorrow' },
    { icon: 'note', tile: 'purple', kind: 'New note', title: 'Questions for the dentist', more: () => 'Ask about the tooth on the left, and the next visit', yes: 'Added to your notes' },
  ]
  const answers = [null, null]
  const answer = (n, yes) => { answers[n] = yes; draw(); say(`${all[n].title}: ${yes ? all[n].yes : 'rejected'}`) }
  const draw = () => redraw(root, all.map((a, n) => h(
    'div', { class: 'card idea' },
    h('div', { class: 'idea-top' }, h('span', { class: 'tile ' + a.tile }, icon(a.icon)), h('div', {}, h('small', {}, a.kind), h('b', {}, a.title), h('div', {}, a.more()))),
    answers[n] === null
      ? h('div', { class: 'pair' }, button('tonal', 'Reject', () => answer(n, false), { 'aria-label': `Reject: ${a.title}` }), button('fill', 'Accept', () => answer(n, true), { icon: 'check', 'aria-label': `Accept: ${a.title}` }))
      : h('p', { class: 'idea-said' }, answers[n] ? a.yes : 'Rejected. Nothing was added.', h('button', { class: 'link', type: 'button', 'aria-label': `Undo: ${a.title}`, onclick: () => { answers[n] = null; draw() } }, 'Undo')),
  )))
  draw()
}

// ── 23:00, a routine ────────────────────────────────────────────────────

function night(root) {
  // It starts and ends by itself, so what there is to press is the time.
  const TIMES = {
    evening: { at: 22.75, says: 'No routine running', next: 'Skip to ' + clock(23), to: 'night' },
    night: { at: 23, says: 'Bedtime running', next: 'Skip to ' + clock(7), to: 'morning' },
    morning: { at: 7, says: 'Bedtime has ended', next: 'Start over', to: 'evening' },
  }
  let time = 'evening'
  let volume = 70
  let before = volume

  const range = h('input', { class: 'slider', type: 'range', min: '0', max: '100', step: '5', id: 'night-volume', 'aria-label': 'Media volume' })
  const level = h('span', {})
  const show = (v) => { range.value = v; level.textContent = Math.round(v / 5) * 5 + '%' }
  range.addEventListener('input', () => { volume = Number(range.value); show(volume) })
  const card = h('div', { class: 'card volume' }, h('label', { for: 'night-volume' }, 'Media volume', level), range)

  function glide(to) {
    const from = volume
    const start = performance.now()
    volume = to
    if (still.matches) return show(to)
    const step = (at) => { const p = Math.min(1, Math.max(0, (at - start) / 450)); show(from + (to - from) * (1 - (1 - p) ** 3)); if (p < 1 && volume === to) requestAnimationFrame(step) }
    requestAnimationFrame(step)
  }
  function skip() {
    time = TIMES[time].to
    if (time === 'night') { before = volume; glide(20); say(`${clock(23)}. Bedtime started: Do Not Disturb on, media volume 20%.`) }
    if (time === 'morning') { glide(before); say(`${clock(7)}. Bedtime ended: Do Not Disturb off, media volume ${before}% again.`) }
    draw()
  }
  function draw() {
    const now = TIMES[time]
    const on = time === 'night'
    redraw(root,
      h('div', { class: 'quick' },
        h('div', { class: 'quick-tile' }, icon('clock'), h('span', {}, h('b', {}, clock(now.at)), h('small', {}, now.says))),
        h('div', { class: 'quick-tile' + (on ? ' on' : '') }, icon('quiet'), h('span', {}, h('b', {}, 'Do Not Disturb'), h('small', {}, on ? 'On' : 'Off')))),
      card,
      h('div', { class: 'card routine' },
        h('div', { class: 'routine-top' }, h('span', { class: 'tile green' }, icon('moon')), h('div', {}, h('b', {}, 'Bedtime'), h('div', { class: 'detail' }, `${clock(23)} to ${clock(7)}, every day`), h('div', { class: 'detail' }, 'Do Not Disturb on, media volume 20%'))),
        button(time === 'morning' ? 'tonal' : 'fill', now.next, skip, { icon: time === 'morning' ? null : 'next', class: `btn btn-wide btn-${time === 'morning' ? 'tonal' : 'fill'}`, 'data-key': 'skip' })))
  }
  show(volume)
  draw()
}

// ── The clock and the sky ───────────────────────────────────────────────

/** How much of each sky there is at an hour of the day. */
const SKIES = { '.sky-dawn': [[5, 0], [6.3, 1], [7.2, 1], [9, 0]], '.sky-day': [[6.6, 0], [9, 1], [16.4, 1], [18.4, 0]], '.sky-dusk': [[16.4, 0], [18, 1], [19.2, 1], [21, 0]], '.sky-stars': [[19.5, 0], [21.5, 1], [29, 1], [30, 0]], '.sun': [[5.6, 0], [6, 1], [18.8, 1], [19.2, 0]], '.moon': [[19.4, 0], [20, 1], [30, 1], [31, 0]] }

function along(points, x) {
  if (x <= points[0][0]) return points[0][1]
  for (let i = 1; i < points.length; i++) {
    const [[x0, y0], [x1, y1]] = [points[i - 1], points[i]]
    if (x <= x1) return y0 + ((y1 - y0) * (x - x0)) / (x1 - x0)
  }
  return points.at(-1)[1]
}

function followDay() {
  const sky = by('sky')
  const text = by('sky-clock')
  const moments = [...document.querySelectorAll('.moment')]
  const links = [...by('agenda').querySelectorAll('a')]
  const line = by('agenda-now')
  let waiting = false

  function place() {
    waiting = false
    const eye = innerHeight * 0.45
    const middles = moments.map((m) => { const r = m.getBoundingClientRect(); return r.top + Math.min(r.height / 2, innerHeight / 2) - eye })
    const hour = along(middles.map((y, i) => [y, Number(moments[i].dataset.time)]), 0)
    text.textContent = clock(Math.round(hour * 12) / 12).replace(/ [AP]M/, '')
    for (const [part, points] of Object.entries(SKIES)) sky.querySelector(part).style.opacity = along(points, hour)
    // Sun and moon rise on the left and set on the right.
    const arc = (el, from, to) => {
      const p = Math.max(0, Math.min(1, (hour - from) / (to - from)))
      el.style.setProperty('--p', p)
      el.style.setProperty('--rise', Math.sin(Math.PI * p))
    }
    arc(sky.querySelector('.sun'), 5.6, 19)
    arc(sky.querySelector('.moon'), 18.5, 29)
    const at = along(middles.map((y, i) => [y, i]), 0)
    const near = Math.round(at)
    links.forEach((a, i) => { if (i === near) a.setAttribute('aria-current', 'true'); else a.removeAttribute('aria-current') })
    if (links[0].offsetHeight) line.style.setProperty('--at', `${links[0].offsetHeight * (at + 1)}px`)
  }
  const ask = () => { if (!waiting) { waiting = true; requestAnimationFrame(place) } }
  addEventListener('scroll', ask, { passive: true })
  addEventListener('resize', ask)
  place()
}

export function startDay() {
  for (const [id, make] of Object.entries({ wake, call, share, shop, drive, ideas, night })) make(by('try-' + id))
  followDay()
}
