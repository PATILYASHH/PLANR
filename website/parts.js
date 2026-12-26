// Small things that the page, the small PLANR and the day all use.

import { TimeText } from './parser.js'

/** An element. What a visitor typed only ever goes in as text. */
export function h(tag, props = {}, ...kids) {
  const el = document.createElement(tag)
  for (const [name, value] of Object.entries(props)) {
    if (value === undefined || value === null || value === false) continue
    if (name.startsWith('on')) el.addEventListener(name.slice(2), value)
    else el.setAttribute(name, value === true ? '' : value)
  }
  el.append(...kids.flat().filter((kid) => kid !== undefined && kid !== null && kid !== false))
  return el
}

export function icon(name) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg')
  svg.setAttribute('class', 'i')
  svg.setAttribute('aria-hidden', 'true')
  const use = document.createElementNS('http://www.w3.org/2000/svg', 'use')
  use.setAttribute('href', '#i-' + name)
  svg.append(use)
  return svg
}

/** Draws [root] anew and keeps the keyboard where it was. */
export function redraw(root, ...kids) {
  const key = root.contains(document.activeElement) ? document.activeElement.dataset.key : null
  root.replaceChildren(...kids.flat().filter(Boolean))
  if (key) root.querySelector(`[data-key="${CSS.escape(key)}"]`)?.focus({ preventScroll: true })
}

/** The visitor's own clock, 12 or 24 hours. */
export const t = new TimeText(!new Intl.DateTimeFormat(undefined, { hour: 'numeric' }).resolvedOptions().hour12)

/** 6.5 is half past six. */
export const clock = (hours) => t.time(new Date(2026, 0, 1, Math.floor(hours), Math.round((hours % 1) * 60)))

export const still = matchMedia('(prefers-reduced-motion: reduce)')

const heard = document.getElementById('say')
/** For screen readers: what a tap has changed somewhere else. */
export function say(text) {
  heard.textContent = ''
  setTimeout(() => { heard.textContent = text }, 60)
}

export const upper = (s) => s.charAt(0).toUpperCase() + s.slice(1)

export function button(kind, text, onclick, more = {}) {
  const { icon: name, ...props } = more
  return h('button', { class: 'btn btn-' + kind, type: 'button', onclick, ...props }, name && icon(name), text)
}

export const tick = (title, done, onclick, key) => h(
  'button',
  { class: 'tick', type: 'button', 'aria-pressed': String(done), 'aria-label': `Done: ${title}`, onclick, 'data-key': key },
  h('i', {}, icon('check')),
)

export const toggle = (label, on, onclick, key) => h(
  'button',
  { class: 'switch', type: 'button', role: 'switch', 'aria-checked': String(on), 'aria-label': label, onclick, 'data-key': key },
  h('i', {}, icon('check')),
)
