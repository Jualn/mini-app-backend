import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'

export const contextFiles = ['api/paths/rbac.yaml', 'api/schemas/rbac.yaml', 'api/paths/admin-query.yaml']

// Read exact Git blobs in one process, without checking out or modifying parallel work.
export function snapshot(cwd, revision, names) {
  assert.match(revision, /^[0-9a-f]{40}$/)
  const lines = names.map(path => revision + ':' + path).join('\n') + '\n'
  const batch = execFileSync('git', ['cat-file', '--batch'], { cwd, input: lines, maxBuffer: 32 * 1024 * 1024 })
  const inputs = new Map()
  let at = 0
  for (const path of names) {
    const end = batch.indexOf(10, at)
    const header = batch.toString('ascii', at, end).split(' ')
    assert.equal(header[1], 'blob', 'Missing pinned input: ' + path)
    const size = Number(header[2])
    inputs.set(path, batch.toString('utf8', end + 1, end + 1 + size).replaceAll('\r\n', '\n'))
    at = end + 2 + size
  }
  return inputs
}
