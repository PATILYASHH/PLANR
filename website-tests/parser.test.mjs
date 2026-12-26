// The website understands a typed plan exactly as the app does. The table is the app's own:
// app/src/test/java/com/exosynk/planr/smart/TypedPlansTest.kt checks it against the app.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import { TimeText, parse, understood, until } from '../website/parser.js'

const table = readFileSync(new URL('../app/src/test/resources/typed-plans.tsv', import.meta.url), 'utf8').trimEnd().split('\n')

test('every plan is understood as in the app', () => {
  const t = new TimeText(true)
  const here = table.map((line) => {
    const [now, typed] = line.split('\t')
    const at = new Date(now)
    const r = parse(typed, at)
    return [now, typed, understood(r, t, at), r.title, r.contact ? `${r.contact.action} ${r.contact.name}` : '-'].join('\t')
  })
  assert.deepEqual(here, table)
})

test('a plan that names no day is for the day that is looked at', () => {
  const now = new Date(2026, 10, 9, 8, 0)
  const thursday = new Date(2026, 10, 12)
  assert.deepEqual(parse('call Maa at 6 pm', now, thursday).at, new Date(2026, 10, 12, 18, 0))
  assert.deepEqual(parse('call Maa tomorrow at 6 pm', now, thursday).at, new Date(2026, 10, 10, 18, 0))
  assert.equal(parse('buy milk', now, thursday).allDay, true)
})

test('a long note keeps every word and gets its first sentence as a title', () => {
  const words = 'Ask the landlord about the leaking tap. The kitchen light needs a new bulb as well, and the door squeaks.'
  const r = parse('note: ' + words, new Date(2026, 10, 9))
  assert.equal(r.title, 'Ask the landlord about the leaking tap.')
  assert.equal(r.body, words)
})

test('times follow the clock of the visitor', () => {
  const now = new Date(2026, 10, 9, 8, 0)
  assert.equal(understood(parse('call Parth at 9 pm', now), new TimeText(false), now), 'Reminder, today at 9:00 PM')
  assert.equal(new TimeText(false).time(new Date(2026, 0, 1, 0, 5)), '12:05 AM')
  assert.equal(new TimeText(false).time(new Date(2026, 0, 1, 12, 0)), '12:00 PM')
})

test('how long until an alarm is rounded up to the next minute, as in the app', () => {
  assert.equal(until(new Date(2026, 10, 9, 23, 30), new Date(2026, 10, 10, 7)), '7 hours 30 minutes')
  assert.equal(until(new Date(2026, 10, 9, 6, 59, 30), new Date(2026, 10, 9, 7)), '1 minute')
  assert.equal(until(new Date(2026, 10, 9, 7), new Date(2026, 10, 11, 8)), '2 days 1 hour')
})
