import { createReadStream } from 'node:fs'
import { stat } from 'node:fs/promises'
import { createServer, request } from 'node:http'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const host = '127.0.0.1'
const port = Number(process.env.DFG_WEB_PORT || 5173)
const backendPort = Number(process.env.DFG_HTTP_PORT || 8080)
const frontend = process.env.DFG_WEB_ROOT || fileURLToPath(new URL('../web/', import.meta.url))
const contentTypes = new Map([
  ['.html', 'text/html; charset=utf-8'], ['.js', 'text/javascript; charset=utf-8'],
  ['.css', 'text/css; charset=utf-8'], ['.json', 'application/json; charset=utf-8'],
  ['.svg', 'image/svg+xml'], ['.png', 'image/png'], ['.jpg', 'image/jpeg'],
  ['.jpeg', 'image/jpeg'], ['.webp', 'image/webp'], ['.gif', 'image/gif'],
  ['.ico', 'image/x-icon'], ['.woff2', 'font/woff2']
])

function reply(res, status, message) {
  res.writeHead(status, { 'Content-Type': 'text/plain; charset=utf-8' })
  res.end(message)
}

function proxy(req, res) {
  const headers = { ...req.headers, host: host + ':' + backendPort }
  for (const key of (req.headers.connection || '').split(',')) {
    delete headers[key.trim().toLowerCase()]
  }
  for (const key of ['connection', 'proxy-connection', 'keep-alive', 'transfer-encoding', 'upgrade', 'te', 'trailer']) delete headers[key]
  const upstream = request({ hostname: host, port: backendPort, method: req.method, path: req.url, headers }, result => {
    const replyHeaders = { ...result.headers }
    delete replyHeaders.connection
    delete replyHeaders['transfer-encoding']
    delete replyHeaders['keep-alive']
    res.writeHead(result.statusCode, replyHeaders)
    result.on('error', () => res.destroy())
    result.pipe(res)
  })
  upstream.on('error', () => {
    if (res.headersSent) res.destroy()
    else reply(res, 502, 'Backend unavailable.')
  })
  res.on('close', () => {
    if (!res.writableFinished) upstream.destroy()
  })
  req.pipe(upstream)
}

const server = createServer(async (req, res) => {
  try {
    const url = new URL(req.url, 'http://127.0.0.1')
    if (url.pathname === '/api' || url.pathname.startsWith('/api/')) {
      return proxy(req, res)
    }
    if (req.method !== 'GET' && req.method !== 'HEAD') return reply(res, 405, 'Method not allowed.')
    const pathname = decodeURIComponent(url.pathname)
    if (/[\x00-\x1f\\:]/.test(pathname)) return reply(res, 400, 'Invalid path.')
    let file = path.resolve(frontend, '.' + pathname)
    const relative = path.relative(frontend, file)
    if (relative === '..' || relative.startsWith('..' + path.sep) || path.isAbsolute(relative)) {
      return reply(res, 404, 'File not found.')
    }
    if (!path.extname(file)) file = path.join(frontend, 'index.html')
    const info = await stat(file)
    if (!info.isFile()) return reply(res, 404, 'File not found.')
    const ext = path.extname(file).toLowerCase()
    res.writeHead(200, {
      'Content-Type': contentTypes.get(ext) || 'application/octet-stream',
      'Content-Length': info.size,
      'Cache-Control': 'no-cache',
      'X-Content-Type-Options': 'nosniff'
    })
    if (req.method === 'HEAD') return res.end()
    createReadStream(file).on('error', () => res.destroy()).pipe(res)
  } catch (error) {
    if (res.headersSent) res.destroy()
    else if (error instanceof URIError || error.code === 'ERR_INVALID_URL') reply(res, 400, 'Invalid URL.')
    else if (error.code === 'ENOENT' || error.code === 'ENOTDIR') reply(res, 404, 'File not found.')
    else reply(res, 500, 'Unable to serve the file.')
  }
})

server.listen(port, host, () => console.log('Open http://' + host + ':' + port + '/'))

