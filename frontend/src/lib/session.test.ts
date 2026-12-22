import { beforeEach, describe, expect, it } from 'vitest'
import { labSessionId, newLabSessionId } from './session'

describe('labSessionId', () => {
  beforeEach(() => sessionStorage.clear())

  it('creates an unguessable id once per tab and keeps it', () => {
    const id = labSessionId()
    expect(id).toMatch(/^tab-[0-9a-f]{32}$/)
    expect(labSessionId()).toBe(id)
  })

  it('replaces a short id from an older version', () => {
    sessionStorage.setItem('jdl.labSession', 'tab-1234abcd')
    expect(labSessionId()).toMatch(/^tab-[0-9a-f]{32}$/)
  })

  it('never repeats', () => {
    expect(newLabSessionId()).not.toBe(newLabSessionId())
  })
})
