// Runs inside DSH's own page. It lets the app read files that DSH creates in the page (blob: and data:
// URLs), which Android's DownloadManager cannot fetch. The app polls it with evaluateJavascript; no app
// object is exposed to the page.
(function () {
  'use strict'
  if (window.__dshRemoteDownloads) return

  // A multiple of three, so that every piece except the last is unpadded base64.
  var PIECE_BYTES = 786432
  var KEEP_MS = 60000
  var saves = new Map()
  var reads = new Map()

  // DSH may revoke the URL right after the click, so take the file name and the bytes during the click.
  function remember(anchor) {
    if (!anchor.hasAttribute('download')) return
    var url = anchor.href
    if (!/^(blob|data):/i.test(url) || saves.has(url)) return
    var bytes = fetch(url).then(function (response) { return response.blob() })
    bytes.catch(function () { /* open() reports the failure if the app asks for this file. */ })
    saves.set(url, { name: anchor.download, bytes: bytes })
    setTimeout(function () { saves.delete(url) }, KEEP_MS)
  }

  function prepareNext(read) {
    if (read.offset >= read.blob.size) {
      read.phase = 'done'
      return
    }
    read.phase = 'wait'
    var end = Math.min(read.offset + PIECE_BYTES, read.blob.size)
    var reader = new FileReader()
    reader.onload = function () {
      var text = String(reader.result)
      read.offset = end
      read.payload = text.slice(text.indexOf(',') + 1)
      read.phase = 'piece'
    }
    reader.onerror = function () { read.phase = 'error' }
    reader.readAsDataURL(read.blob.slice(read.offset, end))
  }

  Object.defineProperty(window, '__dshRemoteDownloads', { value: Object.freeze({
    open: function (id, url) {
      var saved = saves.get(url)
      var read = { phase: 'wait', offset: 0, payload: '', blob: null }
      reads.set(id, read)
      var bytes = saved ? saved.bytes : fetch(url).then(function (response) {
        if (!response.ok) throw new Error('HTTP ' + response.status)
        return response.blob()
      })
      bytes.then(function (blob) {
        read.blob = blob
        read.payload = JSON.stringify({ name: saved ? saved.name : '', type: blob.type })
        read.phase = 'meta'
      }).catch(function () { read.phase = 'error' })
      return 'W'
    },
    // W: not ready; M + JSON: file name and type; C + base64: next piece; D: complete; E: failed; X: unknown id.
    read: function (id) {
      var read = reads.get(id)
      if (!read) return 'X'
      var payload = read.payload
      switch (read.phase) {
        case 'meta': prepareNext(read); return 'M' + payload
        case 'piece': prepareNext(read); return 'C' + payload
        case 'done': reads.delete(id); return 'D'
        case 'error': reads.delete(id); return 'E'
        default: return 'W'
      }
    },
    close: function (id) { reads.delete(id) },
  }) })

  document.addEventListener('click', function (event) {
    var target = event.target
    var anchor = target instanceof Element ? target.closest('a[download]') : null
    if (anchor instanceof HTMLAnchorElement) remember(anchor)
  }, true)
  // Script clicks on an anchor outside the document never reach the listener above.
  var click = HTMLAnchorElement.prototype.click
  HTMLAnchorElement.prototype.click = function () {
    remember(this)
    return click.call(this)
  }
})()
