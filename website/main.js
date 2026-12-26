// The page: its look, the box to type a plan in, the comparison of the themes and the text size.

import { SmallPlanr, showRead } from './demo.js'
import { startDay } from './moments.js'
import { canAdd, parse } from './parser.js'
import { clock, h, icon, say, still, t, tick } from './parts.js'

const html = document.documentElement
const by = (id) => document.getElementById(id)
const each = (what, act) => document.querySelectorAll(what).forEach(act)

html.classList.toggle('h24', t.is24Hour)
if (!t.is24Hour) each('time', (el) => { const [hour, minute] = el.getAttribute('datetime').split(':'); el.textContent = clock(Number(hour) + minute / 60) })

// ── The look of the page ────────────────────────────────────────────────

const FONTS = { classic: ['700 1em "Roboto Flex"'], noir: ['800 1em Sora', '700 1em Manrope'], glass: ['700 1em Inter'] }

const looks = {
  // Glass is always dark. The choice of light or dark is kept for the other two.
  tone: html.dataset.look === 'glass' ? (localGet('planr-theme') ?? (matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')) : html.dataset.tone,

  turn: 0,

  get() { return { look: html.dataset.look, tone: this.tone } },

  /** @param from what was tapped: the new look spreads from there. */
  async set(look, tone, from) {
    const toneShown = look === 'glass' ? 'dark' : tone
    const turn = ++this.turn
    localSet('planr-look', look)
    // Until light or dark is picked, the page follows the visitor's device.
    if (tone !== this.tone) localSet('planr-theme', tone)
    this.tone = tone
    if (html.dataset.look === look && html.dataset.tone === toneShown) return this.show()
    // With its letters there already, nothing jumps once it is on.
    await Promise.race([Promise.all(FONTS[look].map((f) => document.fonts.load(f))), new Promise((ok) => setTimeout(ok, 600))]).catch(() => {})
    if (turn !== this.turn) return // Another one was picked meanwhile.
    const put = () => { html.dataset.look = look; html.dataset.tone = toneShown; this.show() }
    if (still.matches || !document.startViewTransition || document.hidden) return put()
    const r = from?.getBoundingClientRect()
    const [x, y] = r ? [r.left + r.width / 2, r.top + r.height / 2] : [innerWidth / 2, 0]
    const far = Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y))
    await document.startViewTransition(put).ready.catch(() => null)
    html.animate({ clipPath: [`circle(0 at ${x}px ${y}px)`, `circle(${far}px at ${x}px ${y}px)`] }, { duration: 520, easing: 'cubic-bezier(.4, 0, .2, 1)', pseudoElement: '::view-transition-new(root)' })
  },

  show() {
    const { look, tone } = this.get()
    each('[data-pick]', (b) => b.setAttribute('aria-pressed', String(b.dataset.pick === look)))
    each('[name=look]', (i) => { i.checked = i.value === look })
    each('[name=tone]', (i) => { i.checked = i.value === (look === 'glass' ? 'dark' : tone) })
    by('tones').disabled = look === 'glass'
    document.querySelector('meta[name=theme-color]').content = getComputedStyle(html).getPropertyValue('--bg').trim()
    showScreens()
  },
}

function localGet(key) { try { return localStorage.getItem(key) } catch { return null } }
function localSet(key, value) { try { localStorage.setItem(key, value) } catch { /* It lasts until the page is closed. */ } }

each('[data-pick]', (b) => b.addEventListener('click', () => looks.set(b.dataset.pick, looks.tone, b)))
each('[name=look]', (i) => i.addEventListener('change', () => looks.set(i.value, looks.tone, i)))
each('[name=tone]', (i) => i.addEventListener('change', () => looks.set(html.dataset.look, i.value, i)))

// ── Comparing the themes ────────────────────────────────────────────────

let screenShown = 'today'

/** Classic and Noir are compared light or dark, as the page is. */
function showScreens() {
  each('.strip img', (img) => {
    const of = img.dataset.of
    const src = `screens/${screenShown}-${of}-${of === 'glass' ? 'dark' : looks.tone}.webp`
    if (img.getAttribute('src') === src) return
    img.src = src
    if (img.dataset.said === undefined) img.dataset.said = img.alt
    img.alt = screenShown === 'today' && looks.tone === (of === 'noir' ? 'dark' : 'light') ? img.dataset.said : `${screenShown[0].toUpperCase()}${screenShown.slice(1)} in ${of[0].toUpperCase()}${of.slice(1)}.`
  })
}

each('#compare-tabs button', (b) => b.addEventListener('click', () => {
  screenShown = b.dataset.screen
  each('#compare-tabs button', (o) => o.setAttribute('aria-pressed', String(o === b)))
  showScreens()
}))

const stage = document.querySelector('.compare-stage')
const splits = [by('split-a'), by('split-b')]
function split(moved) {
  // The lines push each other along instead of crossing.
  const other = splits.find((s) => s !== moved)
  if (Number(splits[0].value) > Number(splits[1].value)) other.value = moved.value
  stage.style.setProperty('--a', splits[0].value + '%')
  stage.style.setProperty('--b', splits[1].value + '%')
}
splits.forEach((s) => s.addEventListener('input', () => split(s)))

// ── Text size ───────────────────────────────────────────────────────────

const sample = by('size-card')
const phoneRow = (time, title, about, end) => h('div', { class: 'row timed lined' }, h('span', { class: 'when' }, time), tick(title, false, (e) => { const b = e.currentTarget; b.setAttribute('aria-pressed', String(b.getAttribute('aria-pressed') !== 'true')) }), h('span', { class: 'body' }, h('span', { class: 'name' }, title), h('span', { class: 'detail' }, about)), end)
sample.append(
  phoneRow('All day', 'Pay electricity bill', h('span', { class: 'warn' }, 'Overdue since yesterday')),
  h('div', { class: 'row timed lined' }, h('span', { class: 'when' }, clock(10.5)), h('span', { class: 'tile purple' }, icon('event')), h('span', { class: 'body' }, h('span', { class: 'name' }, 'Dentist'), h('span', { class: 'detail' }, `Event, until ${clock(11.25)}`))),
  phoneRow(clock(18), 'Call Maa', 'Weekly'),
)
by('size-range').addEventListener('input', (e) => {
  sample.style.setProperty('--s', e.target.value / 100)
  by('size-out').textContent = e.target.value + '%'
})

// ── Typing a plan ───────────────────────────────────────────────────────

const planr = new SmallPlanr(by('phone'), { get: () => looks.get(), set: (look, tone) => looks.set(look, tone) })
const field = by('plan-text')
const read = by('plan-read')
const add = by('plan-add')

function write(text) {
  field.value = text
  readPlan()
}

function readPlan() {
  const now = new Date()
  const r = parse(field.value, now)
  showRead(read, r, now, 'Type something, or try one of these.')
  add.lastElementChild.textContent = r.typed ? `Add ${r.kind.toLowerCase()}` : 'Add'
  add.disabled = !canAdd(r)
  return r
}

function addPlan() {
  const r = readPlan()
  if (add.disabled) return
  const said = planr.add(r)
  planr.snack(said)
  write('')
}

/** One plan types itself, to show how it goes. The first touch or key ends that. */
const FIRST = 'call Maa at 9 pm'
let opening = !still.matches
const pause = (ms) => new Promise((ok) => setTimeout(ok, ms))
async function open() {
  if (!opening) return write(FIRST)
  await pause(900)
  for (let n = 1; n <= FIRST.length && opening; n++) {
    write(FIRST.slice(0, n))
    await pause(FIRST[n - 1] === ' ' ? 120 : 62)
  }
}
function taken(e) {
  if (!opening) return
  opening = false
  read.setAttribute('role', 'status')
  // Whoever is quicker than the typing adds the whole plan, not half of it.
  if (add.contains(e.target)) write(FIRST)
}
each('#plan, #tries', (el) => ['pointerdown', 'keydown', 'focusin'].forEach((e) => el.addEventListener(e, taken)))

field.addEventListener('focus', () => { if (field.value) field.select() })
field.addEventListener('input', readPlan)
by('plan').addEventListener('submit', (e) => {
  e.preventDefault()
  if (add.disabled) return
  addPlan()
  // On a phone the small PLANR is further down, below the keyboard.
  const phone = by('phone').getBoundingClientRect()
  if (phone.top > innerHeight * 0.7) {
    field.blur()
    by('phone').scrollIntoView({ behavior: still.matches ? 'auto' : 'smooth', block: 'center' })
  }
})
each('#tries button', (b) => b.addEventListener('click', () => {
  write(b.textContent)
  say(read.textContent)
}))

readPlan()
looks.show()
startDay()
open()
