// Puts on the look before anything is drawn, so that the page never flashes in another one.
// What a visitor picks is kept in their own browser and goes nowhere.
(function () {
  var html = document.documentElement
  var fonts = { classic: ['roboto-flex'], noir: ['sora', 'manrope'], glass: ['inter'] }
  var look, tone
  try {
    look = localStorage.getItem('planr-look')
    tone = localStorage.getItem('planr-theme')
  } catch (e) {}
  if (!fonts[look]) look = 'classic'
  if (tone !== 'light' && tone !== 'dark') tone = matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
  html.classList.add('js')
  html.dataset.look = look
  html.dataset.tone = look === 'glass' ? 'dark' : tone
  fonts[look].forEach(function (name) {
    var link = document.createElement('link')
    link.rel = 'preload'
    link.as = 'font'
    link.type = 'font/woff2'
    link.crossOrigin = ''
    link.href = '/fonts/' + name + '.woff2'
    document.head.append(link)
  })
  // The browser's own bar takes the colour of the page.
  addEventListener('load', function () {
    document.querySelector('meta[name=theme-color]').content = getComputedStyle(html).getPropertyValue('--bg').trim()
  })
})()
