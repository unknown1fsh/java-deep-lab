/**
 * One lab session id per browser tab: isolates this tab's trace stream from other tabs/users. In the public demo the
 * id is the only key to the tab's traces, so it carries 128 random bits (#38); shorter ids from older versions are
 * replaced.
 */
const KEY = 'jdl.labSession'
const MIN_LENGTH = 24

export function newLabSessionId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  return `tab-${Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')}`
}

/** The id unlocks this tab's traces in the public demo: show only enough to tell tabs apart (screenshots, demos). */
export function maskSessionId(id: string): string {
  return id.length > 12 ? `${id.slice(0, 12)}…` : id
}

export function labSessionId(): string {
  let id = sessionStorage.getItem(KEY)
  if (!id || id.length < MIN_LENGTH) {
    id = newLabSessionId()
    sessionStorage.setItem(KEY, id)
  }
  return id
}
