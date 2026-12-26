// How PLANR reads a typed plan, for the box on the website: the app's Hinglish.kt, SmartParser.kt
// and TimeText.kt, rule by rule. Nothing typed here leaves the page. website-tests checks these
// rules against the app's own table, so change both together.

const DAYS = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday']
const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December']

const re = (source, flags = 'i') => new RegExp(source, flags)
const upper = (s) => s.charAt(0).toUpperCase() + s.slice(1)
const oneSpace = (s) => s.replace(/\s+/g, ' ').trim()

// ── Days ────────────────────────────────────────────────────────────────

/** 0 is Monday. */
export const weekday = (d) => (d.getDay() + 6) % 7
export const startOfDay = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate())
export const plusDays = (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n, d.getHours(), d.getMinutes())
export const sameDay = (a, b) => startOfDay(a).getTime() === startOfDay(b).getTime()
const daysBetween = (a, b) => Math.round((startOfDay(b) - startOfDay(a)) / 864e5)

/** Null for a day that isn't there, such as 30 February. */
function dayOf(year, month, day) {
  const d = new Date(year, month, day)
  return d.getMonth() === ((month % 12) + 12) % 12 && d.getDate() === day ? d : null
}

const nextWeekday = (today, day, today_too = false) => plusDays(today, ((day - weekday(today) + 7) % 7) || (today_too ? 0 : 7))

/** That day this year, or next year if it already passed. */
function futureDate(today, month, day) {
  if (month < 1 || month > 12) return null
  const d = dayOf(today.getFullYear(), month - 1, day)
  if (!d || d >= today) return d
  return dayOf(today.getFullYear() + 1, month - 1, day) ?? dayOf(today.getFullYear() + 1, month - 1, day - 1)
}

// ── Hinglish ────────────────────────────────────────────────────────────

const HINDI_DAYS = {
  somvar: 'monday', somwar: 'monday', mangalvar: 'tuesday', mangalwar: 'tuesday', budhvar: 'wednesday', budhwar: 'wednesday',
  guruvar: 'thursday', guruwar: 'thursday', brihaspativar: 'thursday', shukravar: 'friday', shukrawar: 'friday',
  shanivar: 'saturday', shaniwar: 'saturday', ravivar: 'sunday', raviwar: 'sunday', itvar: 'sunday', itwar: 'sunday',
}

/** Words that are never part of a person's name in "<name> ko call". */
const NOT_NAME = new Set([
  'kal', 'aaj', 'parso', 'parson', 'subah', 'sawere', 'savere', 'dopahar', 'dopehar', 'shaam', 'sham', 'raat',
  'baje', 'ko', 'mujhe', 'muje', 'abhi', 'roz', 'har', 'din', 'at', 'pm', 'am', 'tomorrow', 'today',
  'morning', 'evening', 'night', 'afternoon', 'every', 'day', ...Object.keys(HINDI_DAYS),
])

const KO_CALL = /\bko\s+(call|phone|fone|ring|message|msg|sms|text|whatsapp|wa)\b(\s+(karna|karo|kar\s*do|kardo|kar|krna|lagana|lagao|bhejna|bhejo))?/i
const IS_NOTE = /^\s*(note|notes|jot|jot down|write down|idea)\s*[:\-]?\s+/i

/** "kal 9 baje parth ko call karna" → "tomorrow at 9 call parth". English passes through unchanged. */
export function normalize(input) {
  // Notes keep their exact words.
  if (IS_NOTE.test(input)) return input.trim()
  let s = ` ${input.trim()} `
  const sub = (pattern, to) => { s = s.replace(re(pattern, 'gi'), to) }

  // "<name> ko call karna" → "call <name>" (name = up to two words before "ko")
  for (let m; (m = KO_CALL.exec(s));) {
    const words = s.slice(0, m.index).split(/\s+/).filter(Boolean)
    const name = []
    for (const w of [...words].reverse()) {
      if (name.length === 2 || NOT_NAME.has(w.toLowerCase()) || /\d/.test(w)) break
      name.unshift(w)
    }
    if (!name.length) break
    s = ` ${words.slice(0, words.length - name.length).join(' ')} ${m[1].toLowerCase()} ${name.join(' ')} ${s.slice(m.index + m[0].length)}`
  }

  // Time of day + "baje": subah/savere = AM, dopahar/shaam/raat = PM.
  const clock = (h, m, half) => ` at ${h}${m ? ':' + m : ''}${half} `
  s = s.replace(/\b(subah|savere|sawere)\s+(\d{1,2})(?::(\d{2}))?\s*baje\b/gi, (_, w, h, m) => clock(h, m, ' am'))
  s = s.replace(/\b(dopahar|dopehar|shaam|sham|raat)\s+(\d{1,2})(?::(\d{2}))?\s*baje\b/gi, (_, w, h, m) => clock(h, m, ' pm'))
  s = s.replace(/\b(\d{1,2})(?::(\d{2}))?\s*baje\s+(subah|savere|sawere)\b/gi, (_, h, m) => clock(h, m, ' am'))
  s = s.replace(/\b(\d{1,2})(?::(\d{2}))?\s*baje\s+(dopahar|dopehar|shaam|sham|raat)\b/gi, (_, h, m) => clock(h, m, ' pm'))
  s = s.replace(/\b(\d{1,2})(?::(\d{2}))?\s*baje(\s+(pe|par|ko|tak))?\b/gi, (_, h, m) => clock(h, m, ''))

  // Repeats
  sub('\\b(har\\s+din|roz|rozana|roj|daily)\\b', ' every day ')
  sub('\\bhar\\s+(hafte|hafta|week)\\b', ' every week ')
  sub('\\bhar\\s+(mahine|mahina|month)\\b', ' every month ')
  sub('\\bhar\\s+saal\\b', ' every year ')
  for (const [hindi, english] of Object.entries(HINDI_DAYS)) {
    sub(`\\bhar\\s+${hindi}\\b`, ` every ${english} `)
    sub(`\\b${hindi}(\\s+(ko|ke\\s+din))?\\b`, ` ${english} `)
  }

  // Days
  sub('\\b(parso|parson)\\b', ' day after tomorrow ')
  sub('\\bkal\\b', ' tomorrow ')
  sub('\\baaj\\s+raat(\\s+ko)?\\b', ' tonight ')
  sub('\\baaj\\b', ' today ')

  // Parts of the day (when no hour was given)
  sub('\\b(subah|savere|sawere)(\\s+ko)?\\b', ' morning ')
  sub('\\b(dopahar|dopehar)(\\s+ko)?\\b', ' afternoon ')
  sub('\\b(shaam|sham)(\\s+ko)?\\b', ' evening ')
  sub('\\braat(\\s+ko)?\\b', ' at night ')

  // Alarms and "remind me", wherever the time sits in between
  const wake = '\\b(utha\\s+dena|utha\\s+do|uthana|utha|jaga\\s+dena|jaga\\s+do|jagana|jaga)\\b'
  if (re(wake).test(s)) s = ' wake me ' + s.replace(re(wake, 'gi'), ' ')
  sub('\\balarm\\s+(laga\\s*do|lagao|lagana|laga\\s*dena|set\\s+karo|set\\s+kar\\s*do|set\\s+karna)\\b', ' set alarm ')
  sub('\\b(yaad\\s+(dilana|dila\\s*do|dilao|dila\\s*dena|rakhna|karwana))\\b', ' ')
  sub('\\b(mujhe|muje)\\b', ' ')

  return oneSpace(s)
}

// ── A plan ──────────────────────────────────────────────────────────────

const DAY = '(mon|tue|tues|wed|weds|thu|thur|thurs|fri|sat|sun)(?:day|nesday|sday|urday|rsday)?'
const MONTH = '(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*'
const HALF = '(am|pm|a\\.m\\.?|p\\.m\\.?)'
const dayIndex = (s) => DAYS.findIndex((d) => d.toLowerCase().startsWith(s.slice(0, 3).toLowerCase()))
const monthNumber = (s) => MONTHS.findIndex((m) => m.toLowerCase().startsWith(s.slice(0, 3).toLowerCase())) + 1

const NAME_STOP = new Set([
  'about', 'for', 'regarding', 're', 'and', 'to', 'at', 'on', 'in', 'back', 'that', 'the', 'with',
  'today', 'tomorrow', 'tonight', 'asap', 'now', 'later', 'again', 'please',
])
const VERBS = { CALL: 'Call', MESSAGE: 'Message', WHATSAPP: 'WhatsApp' }

function toTime(hour, minute, half) {
  if (minute > 59) return null
  const m = half.toLowerCase().replaceAll('.', '')
  const h = m.startsWith('a') ? (hour === 12 ? 0 : hour) : m.startsWith('p') ? (hour === 12 ? 12 : hour + 12) : hour
  return h <= 23 && (!m || (hour >= 1 && hour <= 12)) ? { h, m: minute } : null
}

/** Short words are a title; anything longer gets its first sentence as one and is kept whole below it. */
function asNote(words) {
  if (words.length <= 60) return [upper(words), '']
  const [first] = /^.*?[.!?](?=\s)/.exec(words) ?? [words]
  return [upper(first.slice(0, 60)), words]
}

/**
 * "call to parth at 9 am" → { kind: 'REMINDER', title: 'Call Parth', at: today 9:00, contact: … }
 *
 * @param day what a text that names no day is for; null is as soon as it can be.
 */
export function parse(input, now = new Date(), day = null) {
  const typed = oneSpace(input)
  const text = oneSpace(normalize(input))
  const nothing = { kind: 'REMINDER', title: '', body: '', at: null, allDay: false, repeat: '', alarmDays: 0, contact: null, typed }
  if (!text) return { ...nothing, at: day && startOfDay(day), allDay: !!day }

  const note = /^(note|notes|jot|jot down|write down|idea)\s*[:\-]?\s+(.+)$/i.exec(text)
  if (note) {
    const [title, body] = asNote(note[2].trim())
    return { ...nothing, kind: 'NOTE', title, body }
  }

  let w = ` ${text} `
  const cut = (source) => {
    const m = re(source).exec(w)
    if (!m) return null
    w = w.slice(0, m.index) + ' ' + w.slice(m.index + m[0].length)
    return m.map((g) => g ?? '')
  }
  let m

  // ---- kind ----
  const kind = cut('\\b(wake me( up)?|set (an |my )?alarm( for)?|alarm( for| at)?)\\b') ? 'ALARM' : 'REMINDER'
  cut("\\b(remind me( to| about| that)?|reminder( to| for)?|don'?t forget( to)?|remember to)\\b")

  // ---- repeat ----
  let repeat = ''
  let alarmDays = 0
  let repeatDay = null
  if (cut('\\b(every ?day|daily|each day)\\b')) [repeat, alarmDays] = ['every day', 0b1111111]
  else if (cut('\\b(every |on )?week ?days?\\b')) [repeat, alarmDays] = ['weekdays', 0b0011111]
  else if (cut('\\b(every |on )?weekends?\\b')) [repeat, alarmDays] = ['every week', 0b1100000]
  else if ((m = cut(`\\bevery ${DAY}\\b`))) {
    repeatDay = dayIndex(m[1]);
    [repeat, alarmDays] = ['every week', 1 << repeatDay]
  } else if (cut('\\b(every week|weekly)\\b')) repeat = 'every week'
  else if (cut('\\b(every month|monthly)\\b')) repeat = 'every month'
  else if (cut('\\b(every year|yearly|annually)\\b')) repeat = 'every year'

  // ---- relative time: "in 20 min", "in an hour", "in half an hour" ----
  let at = null
  if ((m = cut('\\bin (\\d{1,3}|a|an|one|half an?|a couple of|couple of) ?(min|mins|minute|minutes|hr|hrs|hour|hours)\\b'))) {
    const n = { a: 1, an: 1, one: 1, 'half a': 0.5, 'half an': 0.5, 'a couple of': 2, 'couple of': 2 }[m[1].toLowerCase()] ?? Number(m[1])
    at = new Date(now.getTime() + Math.trunc(/^h/i.test(m[2]) ? n * 60 : n) * 6e4)
    at.setSeconds(0, 0)
  }

  // ---- date ----
  const today = startOfDay(now)
  let date = null
  let tonight = false
  if (cut('\\b(the )?day after tomorrow\\b')) date = plusDays(today, 2)
  else if (cut('\\b(tomorrow|tmrw|tmr|tomo)\\b')) date = plusDays(today, 1)
  else if (cut('\\btonight\\b')) [date, tonight] = [today, true]
  else if (cut('\\btoday\\b')) date = today
  if (!date && (m = cut(`\\b(?:on )?(?:the )?first ${DAY} of next month\\b`))) {
    date = nextWeekday(new Date(today.getFullYear(), today.getMonth() + 1, 1), dayIndex(m[1]), true)
  }
  if (!date && (m = cut(`\\b(on |this |next |coming )?${DAY}\\b`))) {
    date = nextWeekday(today, dayIndex(m[2]), m[1].trim().toLowerCase() === 'this')
  }
  if (!date) {
    // "25 dec", "25th of december", "dec 25", "december 25th"
    if ((m = cut(`\\b(on )?(\\d{1,2})(st|nd|rd|th)?( of)? ${MONTH}\\b`))) date = futureDate(today, monthNumber(m[5]), Number(m[2]))
    else if ((m = cut(`\\b(on )?${MONTH} (\\d{1,2})(st|nd|rd|th)?\\b`))) date = futureDate(today, monthNumber(m[2]), Number(m[3]))
  }
  // "on 25/12" (day/month)
  if (!date && (m = cut('\\b(on )?(\\d{1,2})/(\\d{1,2})\\b'))) date = futureDate(today, Number(m[3]), Number(m[2]))
  // "on the 1st", "on 15th"
  if (!date && (m = cut('\\bon (the )?(\\d{1,2})(st|nd|rd|th)\\b'))) {
    const inMonth = (n) => dayOf(today.getFullYear(), today.getMonth() + n, Number(m[2]))
    date = inMonth(0) > today ? inMonth(0) : inMonth(1)
  }
  if (!date && repeatDay !== null) date = nextWeekday(today, repeatDay, true)
  const dayNamed = !!(date || at)
  if (!dayNamed) date = day && startOfDay(day)

  // ---- time ----
  let time = null
  let hourOnly = null // "at 9" with no am/pm: resolved below
  const hour = (h) => {
    if (h > 23) return
    time = { h, m: 0 }
    if (h >= 1 && h <= 12) hourOnly = h
  }
  if ((m = cut(`(\\bat |@ ?)?\\b(\\d{1,2})[:.](\\d{2}) ?${HALF}?(?![\\w/])`))) {
    time = toTime(Number(m[2]), Number(m[3]), m[4])
    if (time && !m[4] && m[2] >= 1 && m[2] <= 12) hourOnly = Number(m[2])
  }
  if (!time && (m = cut(`(\\bat |@ ?)?\\b(\\d{1,2}) ?${HALF}(?![\\w])`))) time = toTime(Number(m[2]), 0, m[3])
  if (!time && (m = cut("(\\bat |@ ?)(\\d{1,2})( ?o'?clock)?\\b"))) hour(Number(m[2]))
  // "alarm 7", "wake me 6": for alarms a lone number is the hour.
  if (!time && kind === 'ALARM' && (m = cut('\\b(\\d{1,2})\\b'))) hour(Number(m[1]))
  if (!time) {
    if (cut('\\b(at )?(noon|midday)\\b')) time = { h: 12, m: 0 }
    else if (cut('\\b(at )?midnight\\b')) time = { h: 23, m: 59 }
    else if (cut('\\b(in the |this |tomorrow )?morning\\b')) time = { h: 9, m: 0 }
    else if (cut('\\b(in the |this )?afternoon\\b')) time = { h: 14, m: 0 }
    else if (cut('\\b(in the |this )?evening\\b')) time = { h: 18, m: 0 }
    else if (cut('\\bat night\\b')) time = { h: 21, m: 0 }
    else if (tonight) time = { h: 20, m: 0 }
  }

  // Hour without am/pm: alarms mean the morning; otherwise the next time it comes round.
  if (hourOnly !== null && time) {
    const am = { h: hourOnly % 12, m: time.m }
    const pm = { h: am.h + 12, m: time.m }
    const ahead = (t) => now.getHours() * 60 + now.getMinutes() < t.h * 60 + t.m
    if (kind === 'ALARM') time = am
    else if (tonight) time = pm
    else if (date && !sameDay(date, today)) time = hourOnly <= 6 ? pm : am // "tomorrow at 5" → 5 PM
    else if (ahead(am)) time = am
    else if (ahead(pm)) time = pm
    else [date, time] = [plusDays(today, 1), am]
  }

  // ---- combine ----
  let allDay = false
  if (!at) {
    if (time) {
      const on = date ?? today
      at = new Date(on.getFullYear(), on.getMonth(), on.getDate(), time.h, time.m)
      if (at <= now) {
        if (!date) at = plusDays(at, 1)
        else if (repeatDay !== null) at = plusDays(at, 7)
      }
    } else if (date && kind !== 'ALARM') [at, allDay] = [startOfDay(date), true]
  }
  // "Weekdays at 7", said on a Friday evening, starts on Monday.
  if (alarmDays && !dayNamed && at) while (!(alarmDays & (1 << weekday(at)))) at = plusDays(at, 1)

  // ---- contact: "call (to) parth", "message mom", "whatsapp rahul sharma" ----
  let contact = null
  let title = oneSpace(w)
  const who = /\b(call|phone|ring|dial|message|msg|text|sms|whatsapp|wa|ping)\s+(to\s+)?([\p{L}][\p{L}'.\-]*)(\s+[\p{L}][\p{L}'.\-]*)?/iu.exec(title)
  if (who && !NAME_STOP.has(who[3].toLowerCase())) {
    const rest = who[4] ?? ''
    const second = NAME_STOP.has(rest.trim().toLowerCase()) ? '' : rest.trim()
    const name = second ? `${who[3]} ${second}` : who[3]
    const verb = who[1].toLowerCase()
    const action = /^(message|msg|text|sms|ping)$/.test(verb) ? 'MESSAGE' : /^(whatsapp|wa)$/.test(verb) ? 'WHATSAPP' : 'CALL'
    contact = { action, name }
    // "call to parth about x" → "Call Parth about x"
    const end = who.index + who[0].length - (second ? 0 : rest.length)
    title = title.slice(0, who.index) + VERBS[action] + ' ' + name.split(' ').map(upper).join(' ') + title.slice(end)
  }
  title = upper(oneSpace(title).replace(/^[ ,.\-:;]+|[ ,.\-:;]+$/g, ''))

  return { ...nothing, kind, title, at, allDay, repeat, alarmDays, contact }
}

// ── In words ────────────────────────────────────────────────────────────

/** Times and days in words, on the 12 or 24-hour clock. */
export class TimeText {
  constructor(is24Hour) { this.is24Hour = is24Hour }

  time(d) {
    const [h, m] = [d.getHours(), String(d.getMinutes()).padStart(2, '0')]
    return this.is24Hour ? `${String(h).padStart(2, '0')}:${m}` : `${h % 12 || 12}:${m} ${h < 12 ? 'AM' : 'PM'}`
  }

  /** "today", "Monday" within the coming week, otherwise the date. */
  day(d, now) {
    const n = daysBetween(now, d)
    if (n >= -1 && n <= 1) return ['yesterday', 'today', 'tomorrow'][n + 1]
    if (n > 1 && n < 7) return DAYS[weekday(d)]
    return this.date(d, now)
  }

  /** "Friday 25 December", with the year only if it isn't this one. */
  date(d, now) {
    const year = d.getFullYear() === now.getFullYear() ? '' : ` ${d.getFullYear()}`
    return `${DAYS[weekday(d)]} ${d.getDate()} ${MONTHS[d.getMonth()]}${year}`
  }

  at(d, allDay, now) { return allDay ? `${this.day(d, now)}, all day` : `${this.day(d, now)} at ${this.time(d)}` }

  /** The days of an alarm: "Mon to Fri", "Mon, Wed". */
  days(mask) {
    if (!mask) return 'once'
    if (mask === 0b1111111) return 'every day'
    if (mask === 0b0011111) return 'Mon to Fri'
    if (mask === 0b1100000) return 'Sat and Sun'
    return DAYS.filter((_, i) => mask & (1 << i)).map((d) => d.slice(0, 3)).join(', ')
  }
}

/** "7 hours 30 minutes", rounded up to the next minute. */
export function until(now, at) {
  const all = Math.floor((at - now + 59_999) / 60_000)
  const parts = [[Math.floor(all / 1440), 'day'], [Math.floor(all / 60) % 24, 'hour'], [all % 60, 'minute']].filter(([n]) => n > 0)
  return (parts.length ? parts : [[0, 'minute']]).map(([n, what]) => `${n} ${what}${n === 1 ? '' : 's'}`).join(' ')
}

/** "Every week", without saying which day, is the day it is for. */
export const alarmDaysOf = (r) => r.alarmDays || r.repeat !== 'every week' || !r.at ? r.alarmDays : 1 << weekday(r.at)

export const canAdd = (r) => r.typed !== '' && (r.kind !== 'ALARM' || !!r.at)

/** What was understood, to check before adding it: "Reminder, tomorrow at 18:00". */
export function understood(r, t, now) {
  if (r.kind === 'NOTE') return 'Note'
  if (r.kind === 'REMINDER') return ['Reminder', r.at ? t.at(r.at, r.allDay, now) : 'no date', r.repeat].filter(Boolean).join(', ')
  if (!r.at) return 'Alarm. Add a time, like "at 6:30"'
  return alarmDaysOf(r) ? `Alarm at ${t.time(r.at)}, ${t.days(alarmDaysOf(r))}` : `Alarm, ${t.at(r.at, false, now)}`
}
