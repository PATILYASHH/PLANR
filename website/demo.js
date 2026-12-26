// The small PLANR beside the title: the app's Today, Reminders, Alarms and Notes with an example
// day in them. It is drawn from one list of items and forgets everything when the page is closed.

import { alarmDaysOf, canAdd, parse, plusDays, sameDay, startOfDay, understood, until, weekday } from './parser.js'
import { button, h, icon, redraw, say, t, tick, toggle, upper } from './parts.js'

const TABS = [['today', 'Today'], ['reminder', 'Reminders'], ['alarm', 'Alarms'], ['note', 'Notes']]
const OFTEN = { 'every day': 'Daily', weekdays: 'Weekdays', 'every week': 'Weekly', 'every month': 'Monthly', 'every year': 'Yearly' }
const LISTS = { home: 'Home', work: 'Work' }

let last = 0
const item = (kind, title, at, more = {}) => ({ id: ++last, kind, title, at, allDay: false, repeat: '', days: 0, on: true, done: false, ...more })

/** An ordinary day, set around the visitor's own. What is over by now is done. */
function exampleDay(now) {
  const at = (day, hour, minute = 0) => new Date(now.getFullYear(), now.getMonth(), now.getDate() + day, hour, minute)
  const due = (title, when, more) => item('reminder', title, when, { done: !more?.allDay && when <= now, ...more })
  return [
    item('reminder', 'Pay electricity bill', at(-1, 0), { allDay: true, list: 'home' }),
    due('Renew passport', at(0, 0), { allDay: true }),
    item('alarm', 'Wake up', at(0, 7), { days: 127 }),
    item('event', 'Dentist', at(0, 10, 30), { until: at(0, 11, 15), where: 'Main Street 5' }),
    due('Send invoice', at(0, 13), { list: 'work' }),
    due('Call Maa', at(0, 18), { list: 'home', repeat: 'every week', reach: 'call' }),
    item('alarm', 'Take medicine', at(0, 21, 45), { days: 127 }),
    due('Book train tickets', at(1, 12), { list: 'home' }),
    due('Team meeting', at(2, 10), { list: 'work', repeat: 'every week' }),
    due('Return library books', at(3, 0), { allDay: true, list: 'home' }),
    item('event', 'Dinner with Asha', at(4, 19, 30), { until: at(4, 21, 30) }),
    due('Water the plants', at(5, 9), { list: 'home' }),
    item('note', 'Shopping', null, { hue: 'blue', pinned: true, checks: [['Milk', true], ['Rice, 5 kg', false], ['Batteries', false]] }),
    item('note', 'Gift ideas', null, { hue: 'yellow', body: 'Headphones for Asha\nA plant for the office', foot: 'Yesterday' }),
    item('note', 'Packing', null, { hue: 'purple', checks: [['Charger', true], ['Passport', true], ['Rain jacket', false]] }),
    item('note', 'Meeting', null, { body: 'Ask about the new dates', foot: 'Friday' }),
  ]
}

export class SmallPlanr {
  /** @param looks reads and changes the look of the page: { get(), set(look, tone) } */
  constructor(root, looks) {
    this.looks = looks
    this.items = exampleDay(new Date())
    this.tab = 'today'
    this.day = startOfDay(new Date())
    this.month = false
    this.page = h('div', { class: 'page', tabindex: '0', role: 'group', 'aria-label': 'Small PLANR' })
    this.bar = h('div', { class: 'bar', role: 'group', 'aria-label': 'Tabs of the small PLANR' })
    this.screen = h('div', { class: 'screen' }, this.page, this.bar)
    root.replaceChildren(this.screen)
    this.draw()
    // The line for now moves on by itself.
    setInterval(() => { if (!document.hidden && !this.sheet) this.draw() }, 60_000)
  }

  // ── What there is ──

  on(day) {
    const counts = (i) => {
      if (i.kind === 'note' || !i.at) return false
      if (i.kind === 'alarm') return i.on && (i.days ? !!(i.days & (1 << weekday(day))) : sameDay(i.at, day))
      if (sameDay(i.at, day)) return true
      if (i.kind !== 'reminder' || !i.repeat || i.at > day) return false
      const n = Math.round((startOfDay(day) - startOfDay(i.at)) / 864e5)
      return { 'every day': true, weekdays: weekday(day) < 5, 'every week': n % 7 === 0, 'every month': day.getDate() === i.at.getDate(), 'every year': false }[i.repeat]
    }
    const minutes = (i) => (i.allDay ? -1 : i.at.getHours() * 60 + i.at.getMinutes())
    return this.items.filter(counts).sort((a, b) => minutes(a) - minutes(b) || a.id - b.id)
  }

  /** @param r from the parser. Returns what the app says after adding it. */
  add(r, now = new Date()) {
    if (r.kind === 'NOTE') {
      this.items.push(item('note', r.title, null, { body: r.body || undefined, foot: 'Today' }))
      this.tab = 'note'
    } else {
      const days = r.kind === 'ALARM' ? alarmDaysOf(r) : 0
      const made = item(r.kind.toLowerCase(), r.title || (r.kind === 'ALARM' ? 'Alarm' : r.typed), r.at, {
        allDay: r.allDay, repeat: r.kind === 'ALARM' ? '' : r.repeat, days, reach: r.contact && (r.contact.action === 'CALL' ? 'call' : 'message'),
      })
      // An alarm for some days first rings on the next of them.
      if (days) while (!(days & (1 << weekday(made.at))) || made.at <= now) made.at = plusDays(made.at, 1)
      this.items.push(made)
      this.tab = r.at ? 'today' : 'reminder'
      if (r.at) this.day = startOfDay(made.at)
    }
    this.fresh = last
    this.month = false
    this.close()
    this.draw()
    const row = this.page.querySelector('.fresh')
    if (row) this.page.scrollTop = Math.max(0, row.offsetTop - this.page.clientHeight / 2)
    this.fresh = 0
    if (r.kind === 'NOTE') return 'Note added'
    const made = this.items.at(-1)
    return r.kind === 'ALARM' ? `Alarm in ${until(now, made.at)}` : `Added: ${made.title}${r.at ? ', ' + t.at(r.at, r.allDay, now) : ''}`
  }

  snack(text, undo) {
    this.screen.querySelector('.snack')?.remove()
    clearTimeout(this.timer)
    const bar = h('div', { class: 'snack' }, h('span', {}, text), undo && h('button', { class: 'link', type: 'button', onclick: () => { undo(); bar.remove(); this.draw(); say('Undone') } }, 'Undo'))
    this.screen.append(bar)
    say(text)
    this.timer = setTimeout(() => bar.remove(), undo ? 9000 : 5000)
  }

  complete(i) {
    i.done = !i.done
    this.draw()
    if (i.done) this.snack(`Done: ${i.title}`, () => { i.done = false })
  }

  doToday(i) {
    const was = [i.at, i.allDay]
    i.at = startOfDay(new Date())
    i.allDay = true
    this.fresh = i.id
    this.draw()
    this.fresh = 0
    this.snack(`Moved to today: ${i.title}`, () => { [i.at, i.allDay] = was })
  }

  // ── Drawing ──

  draw() {
    const now = new Date()
    this.screen.classList.toggle('h24', t.is24Hour)
    const drawn = { today: () => this.today(now), reminder: () => this.reminders(now), alarm: () => this.alarms(now), note: () => this.notes() }[this.tab]()
    redraw(this.page, h('div', { class: 'tab-top' }, h('span', { class: 'tab-title' }, TABS.find(([id]) => id === this.tab)[1]), this.round('search', 'Search', () => this.search()), this.round('settings', 'Settings', () => this.settings())), drawn)
    const tabs = TABS.map(([id, name]) => h(
      'button',
      { class: 'tab', type: 'button', 'aria-pressed': String(id === this.tab), 'data-key': 'tab-' + id, onclick: () => { this.tab = id; this.page.scrollTop = 0; if (id === 'today') this.day = startOfDay(new Date()); this.draw() } },
      h('i', {}, icon(id + (id === this.tab && (id === 'today' || id === 'note') ? '-on' : ''))), name,
    ))
    tabs.splice(2, 0, h('button', { class: 'add', type: 'button', 'aria-label': 'Add to your day', 'data-key': 'add', onclick: () => this.addSheet() }, icon('add')))
    redraw(this.bar, tabs)
  }

  round(name, label, onclick) {
    return h('button', { class: 'round', type: 'button', 'aria-label': label, onclick, 'data-key': name }, icon(name))
  }

  today(now) {
    const isToday = sameDay(this.day, now)
    const entries = this.on(this.day)
    const overdue = isToday ? this.items.filter((i) => i.kind === 'reminder' && !i.done && i.at && !i.repeat && startOfDay(i.at) < startOfDay(now)) : []
    const line = isToday && entries.some((i) => !i.allDay) ? entries.filter((i) => i.allDay || minutesOf(i.at) <= minutesOf(now)).length : -1
    const rows = entries.map((i) => this.row(i))
    if (line >= 0) rows.splice(line, 0, h('div', { class: 'now-line' }, `Now ${t.time(now)}`))
    return [
      h(
        'div', { class: 'date' }, `${t.date(this.day, now).replace(' ', ', ')}`,
        h('span', {}, !isToday && h('button', { class: 'link', type: 'button', 'data-key': 'back', onclick: () => { this.day = startOfDay(now); this.draw() } }, 'Today'), h('button', { class: 'link', type: 'button', 'aria-expanded': String(this.month), 'data-key': 'month', onclick: () => { this.month = !this.month; this.draw() } }, this.month ? 'Week' : 'Month', icon('down'))),
      ),
      this.days(now),
      overdue.length > 0 && [h('p', { class: 'part' }, 'Overdue'), h('div', { class: 'card rows' }, overdue.map((i) => this.overdueRow(i, now)))],
      h('p', { class: 'part' }, 'Your day'),
      rows.length ? h('div', { class: 'card rows' }, rows) : h('div', { class: 'card empty' }, isToday ? 'Nothing planned for today' : 'Nothing planned for this day', this.day >= startOfDay(now) && h('div', {}, button('tonal', 'Add something', () => this.addSheet(), { icon: 'add', 'data-key': 'something' }))),
    ].flat()
  }

  days(now) {
    const first = this.month ? new Date(this.day.getFullYear(), this.day.getMonth(), 1) : plusDays(this.day, -weekday(this.day))
    const count = this.month ? new Date(first.getFullYear(), first.getMonth() + 1, 0).getDate() : 7
    const day = (n) => {
      const d = plusDays(first, n)
      const planned = this.on(d).filter((i) => !i.done).length
      const [name, date] = t.date(d, now).split(/ (.*)/)
      const plans = planned ? `, ${planned} planned` : ''
      return h(
        'button',
        { class: 'd' + (sameDay(d, now) ? ' is-today' : ''), type: 'button', 'aria-pressed': String(sameDay(d, this.day)), 'data-key': 'day-' + d.toDateString(), onclick: () => { this.day = d; this.draw() } },
        // Seen as "Mon 21", heard as "Mon 21 December, 2 planned".
        this.month ? h('span', { class: 'only-heard' }, name + ' ') : h('span', {}, name.slice(0, 3) + ' '), h('b', {}, d.getDate()), h('span', { class: 'only-heard' }, ' ' + date.replace(/^\d+ /, '') + plans), h('div', { class: 'dots' }, Array.from({ length: Math.min(3, planned) }, () => h('i'))),
      )
    }
    return h(
      'div', { class: `card ${this.month ? 'month' : 'week'}` },
      this.month && ['M', 'T', 'W', 'T', 'F', 'S', 'S'].map((d) => h('span', { 'aria-hidden': 'true' }, d)),
      this.month && Array.from({ length: weekday(first) }, () => h('i')),
      Array.from({ length: count }, (_, n) => day(n)),
    )
  }

  list(i) { return i.list && h('span', { class: 'dot c-' + i.list }, LISTS[i.list]) }

  reach(i) { return i.reach && this.round(i.reach, `${i.reach === 'call' ? 'Call' : 'Message'}, for ${i.title}`, () => this.snack(`On your phone, this opens your ${i.reach === 'call' ? 'phone' : 'messages'} app.`)) }

  row(i) {
    const about = {
      reminder: [i.done && h('span', {}, 'Done'), i.repeat && h('span', {}, OFTEN[i.repeat]), this.list(i)],
      alarm: [h('span', {}, i.title === 'Alarm' ? upper(t.days(i.days)) : `Alarm, ${t.days(i.days)}`)],
      event: [h('span', {}, ['Event', `until ${i.until && t.time(i.until)}`, i.where].filter(Boolean).join(', '))],
    }[i.kind].filter(Boolean)
    return h(
      'div', { class: `row timed lined${i.done ? ' done' : ''}${i.id === this.fresh ? ' fresh' : ''}` },
      h('span', { class: 'when' }, i.allDay ? 'All day' : t.time(i.at)),
      i.kind === 'reminder' ? tick(i.title, i.done, () => this.complete(i), 'tick-' + i.id) : h('span', { class: 'tile ' + (i.kind === 'event' ? 'purple' : 'plain') }, icon(i.kind)),
      h('span', { class: 'body' }, h('span', { class: 'name' }, i.title), about.length > 0 && h('span', { class: 'detail' }, about)),
      this.reach(i),
    )
  }

  overdueRow(i, now) {
    return h(
      'div', { class: 'row lined' }, tick(i.title, i.done, () => this.complete(i), 'tick-' + i.id),
      h('span', { class: 'body' }, h('span', { class: 'name' }, i.title), h('span', { class: 'detail' }, h('span', { class: 'warn' }, [upper(t.day(i.at, now)), LISTS[i.list]].filter(Boolean).join(', ')))),
      h('button', { class: 'link', type: 'button', 'aria-label': `Do today: ${i.title}`, 'data-key': 'do-' + i.id, onclick: () => this.doToday(i) }, 'Do today'),
    )
  }

  reminders(now) {
    const today = startOfDay(now)
    const sunday = plusDays(today, 6 - weekday(today))
    const group = (i) => {
      if (i.done) return 'Completed'
      if (!i.at) return 'No date'
      const d = startOfDay(i.at)
      if (i.allDay ? d < today : i.at < now) return 'Overdue'
      return sameDay(d, today) ? 'Today' : sameDay(d, plusDays(today, 1)) ? 'Tomorrow' : d <= sunday ? 'This week' : 'Later'
    }
    const all = this.items.filter((i) => i.kind === 'reminder').sort((a, b) => (a.at ?? Infinity) - (b.at ?? Infinity))
    const when = (i, g) => {
      const due = !i.at ? 'Any time' : g === 'Completed' ? 'Done today' : g === 'Today' || g === 'Tomorrow' ? (i.allDay ? 'All day' : t.time(i.at)) : g === 'Overdue' ? upper(t.day(i.at, now)) : upper(t.at(i.at, i.allDay, now))
      return h('span', { class: g === 'Overdue' ? 'warn' : '' }, due + (i.repeat && g !== 'Completed' ? ', ' + OFTEN[i.repeat].toLowerCase() : ''))
    }
    return ['Overdue', 'Today', 'Tomorrow', 'This week', 'Later', 'No date', 'Completed'].map((g) => [g, all.filter((i) => group(i) === g)]).filter(([, those]) => those.length).map(([g, those]) => [
      h('p', { class: 'part' }, g),
      h('div', { class: 'card rows' }, those.map((i) => h(
        'div', { class: `row lined${i.done ? ' done' : ''}${i.id === this.fresh ? ' fresh' : ''}` }, tick(i.title, i.done, () => this.complete(i), 'tick-' + i.id),
        h('span', { class: 'body' }, h('span', { class: 'name' }, i.title), h('span', { class: 'detail' }, when(i, g), this.list(i))), this.reach(i),
      ))),
    ]).flat()
  }

  alarms(now) {
    const next = (i) => { let at = new Date(startOfDay(now).setHours(i.at.getHours(), i.at.getMinutes())); if (!i.days) return i.at; while (at <= now || !(i.days & (1 << weekday(at)))) at = plusDays(at, 1); return at }
    const all = this.items.filter((i) => i.kind === 'alarm').sort((a, b) => minutesOf(a.at) - minutesOf(b.at))
    const soonest = all.filter((i) => i.on).sort((a, b) => next(a) - next(b))[0]
    return [
      h('p', { class: 'read' }, icon('clock'), soonest ? `Next: ${soonest.title}, ${t.at(next(soonest), false, now)}` : 'No alarm is on'),
      h('div', { class: 'card rows' }, all.map((i) => h(
        'div', { class: `row lined alarm-row${i.on ? '' : ' off'}` },
        h('span', { class: 'body' }, h('span', { class: 'alarm-time' }, t.time(i.at)), h('span', { class: 'name' }, i.title), h('span', { class: 'detail' }, (i.on ? '' : 'Off, ') + (i.days ? (i.on ? upper(t.days(i.days)) : t.days(i.days)) : upper(t.day(i.at, now))))),
        toggle(`${i.title}, ${t.time(i.at)}`, i.on, () => { i.on = !i.on; this.draw() }, 'switch-' + i.id),
      ))),
    ]
  }

  notes() {
    const card = (i) => {
      const done = i.checks?.filter(([, yes]) => yes).length
      return h(
        'div', { class: `card note${i.pinned ? ' wide' : ''}${i.hue ? ' n-' + i.hue : ''}${i.id === this.fresh ? ' fresh' : ''}` },
        h('span', { class: 'name' }, i.title, i.pinned && icon('pin')), i.body && h('p', {}, i.body),
        i.checks?.map((c, n) => h('button', { class: 'check', type: 'button', role: 'checkbox', 'aria-checked': String(c[1]), 'data-key': `check-${i.id}-${n}`, onclick: () => { c[1] = !c[1]; this.draw() } }, icon(c[1] ? 'box-on' : 'box'), h('span', {}, c[0]))),
        h('small', {}, i.checks ? `${done} of ${i.checks.length} done` : i.foot),
      )
    }
    const all = this.items.filter((i) => i.kind === 'note').reverse()
    return [
      h('p', { class: 'part' }, 'Pinned'), ...all.filter((i) => i.pinned).map(card),
      h('p', { class: 'part' }, 'Other notes'), h('div', { class: 'notes' }, all.filter((i) => !i.pinned).map(card)),
    ]
  }

  // ── Sheets ──

  open(title, ...kids) {
    const from = document.activeElement
    this.screen.querySelector('.snack')?.remove()
    const back = h(
      'div', { class: 'sheet-back', onclick: (e) => { if (e.target === back) this.close() }, onkeydown: (e) => { if (e.key === 'Escape') this.close() } },
      h('div', { class: 'sheet', role: 'dialog', 'aria-label': title }, h('div', { class: 'sheet-top' }, title, this.round('close', 'Close', () => this.close())), kids),
    )
    this.sheet = { back, from }
    this.page.inert = this.bar.inert = true
    this.screen.append(back)
    // Where the visitor goes on: the field, or what is chosen now.
    back.querySelector('input, [aria-pressed=true]').focus({ preventScroll: true })
  }

  close() {
    if (!this.sheet) return
    this.sheet.back.remove()
    this.page.inert = this.bar.inert = false
    const key = this.sheet.from?.dataset?.key
    this.sheet = null
    if (key) this.screen.querySelector(`[data-key="${CSS.escape(key)}"]`)?.focus({ preventScroll: true })
  }

  addSheet() {
    const day = this.tab === 'today' && this.day > new Date() ? this.day : null
    const box = planBox(day, (r) => this.snack(this.add(r)))
    this.open('Add to your day', day && h('p', { class: 'quiet' }, `For ${t.day(day, new Date())}, unless you name another day.`), box.form)
  }

  search() {
    const found = h('div', { class: 'rows' })
    const look = (words) => {
      const those = words.trim() ? this.items.filter((i) => [i.title, i.body, ...(i.checks ?? []).map(([c]) => c)].join(' ').toLowerCase().includes(words.trim().toLowerCase())) : []
      const tile = { reminder: 'blue', alarm: 'plain', note: 'purple', event: 'purple' }
      found.replaceChildren(...(those.length ? those.map((i) => h('div', { class: 'row lined' }, h('span', { class: 'tile ' + tile[i.kind] }, icon(i.kind)), h('span', { class: 'body' }, h('span', { class: 'name' }, i.title), h('span', { class: 'detail' }, upper(i.kind) + (i.at ? ', ' + (i.days ? t.time(i.at) : t.at(i.at, i.allDay, new Date())) : ''))))) : [h('p', { class: 'quiet' }, words.trim() ? `Nothing with “${words.trim()}”` : 'Try “call”, “milk” or “wake”.')]))
    }
    look('')
    this.open('Search', h('input', { class: 'field', type: 'search', 'aria-label': 'Search reminders, notes and alarms', oninput: (e) => look(e.target.value) }), h('div', { role: 'status' }, found))
  }

  settings() {
    const { look, tone } = this.looks.get()
    const pick = (label, on, set) => h('button', { class: 'choice', type: 'button', 'aria-pressed': String(on), onclick: () => { set(); this.close(); this.draw() } }, label)
    this.open(
      'Theme',
      h('div', { role: 'group', 'aria-label': 'Theme' }, [['classic', 'Classic'], ['noir', 'Noir'], ['glass', 'Glass']].map(([id, name]) => pick(name, id === look, () => this.looks.set(id, tone)))),
      look !== 'glass' && h('div', { role: 'group', 'aria-label': 'Light or dark' }, [h('p', { class: 'part' }, 'Light or dark'), ...[['light', 'Light'], ['dark', 'Dark']].map(([id, name]) => pick(name, id === tone, () => this.looks.set(look, id)))]),
    )
  }
}

const minutesOf = (d) => d.getHours() * 60 + d.getMinutes()

// ── Typing a plan ───────────────────────────────────────────────────────

const KIND_ICON = { REMINDER: 'clock', ALARM: 'alarm', NOTE: 'note' }

/** Shows in [out] what [r] was understood as, as the app does. */
export function showRead(out, r, now, hint = '') {
  if (!r.typed) return out.replaceChildren(h('span', {}, hint))
  const who = r.kind === 'REMINDER' && r.contact
  const does = who && { CALL: 'Call', MESSAGE: 'Message', WHATSAPP: 'WhatsApp' }[who.action]
  out.replaceChildren(icon(KIND_ICON[r.kind]), h('span', {}, understood(r, t, now), who && h('small', {}, `With a ${does} button, if ${upper(who.name)} is in your contacts`)))
}

/**
 * A box to type a plan in, for a sheet.
 *
 * @param day what a plan that names no day is for, or null.
 * @param onAdd gets what the parser made of it.
 */
export function planBox(day, onAdd, text = '') {
  const field = h('input', { class: 'field', type: 'text', maxlength: '300', autocomplete: 'off', enterkeyhint: 'done', placeholder: 'Dentist on Friday at 4 pm', value: text })
  const read = h('p', { class: 'read', role: 'status' })
  const word = h('span', {}, 'Add')
  const go = h('button', { class: 'btn btn-fill btn-wide', type: 'submit' }, icon('add'), word)
  const update = () => {
    const now = new Date()
    const r = parse(field.value, now, day)
    showRead(read, r, now)
    word.textContent = r.typed ? `Add ${r.kind.toLowerCase()}` : 'Add'
    go.disabled = !canAdd(r)
  }
  field.addEventListener('input', update)
  update()
  const form = h('form', { onsubmit: (e) => { e.preventDefault(); const r = parse(field.value, new Date(), day); if (canAdd(r)) onAdd(r) } }, h('label', {}, 'What do you want to plan?', field), read, go)
  return { form, field, set: (words) => { field.value = words; update() } }
}
