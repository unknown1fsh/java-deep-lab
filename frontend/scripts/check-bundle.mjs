import { log } from 'node:console'
import process from 'node:process'
import { readFileSync } from 'node:fs'
import { fileURLToPath, URL } from 'node:url'
import { gzipSync } from 'node:zlib'
import { resolve } from 'node:path'

const dist = fileURLToPath(new URL('../dist/', import.meta.url))
const manifest = JSON.parse(readFileSync(resolve(dist, '.vite/manifest.json'), 'utf8'))
const visited = new Set()
const assets = new Set()

function collect(key) {
  if (visited.has(key)) return
  visited.add(key)
  const { file, imports = [], css = [] } = manifest[key]
  assets.add(file)
  css.forEach((asset) => assets.add(asset))
  imports.forEach(collect)
}

collect('index.html')
for (const name of ['LabPage', 'LayerDurationChart', 'SourcePanel']) {
  const key = `src/features/lab/${name}.tsx`
  if (!manifest[key]?.isDynamicEntry || visited.has(key)) {
    throw new Error(`${name} must remain outside the initial import graph`)
  }
}

const budgets = { '.js': 180_000, '.css': 8_000 }
for (const [extension, limit] of Object.entries(budgets)) {
  const bytes = [...assets]
    .filter((asset) => asset.endsWith(extension))
    .reduce((total, asset) => total + gzipSync(readFileSync(resolve(dist, asset))).length, 0)
  log(`Initial ${extension.slice(1).toUpperCase()}: ${bytes} / ${limit} gzip bytes`)
  if (bytes > limit) process.exitCode = 1
}
