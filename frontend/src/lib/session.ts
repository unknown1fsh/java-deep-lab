/**
 * One lab session id per browser tab: isolates this tab's trace stream from other tabs/users. In the public demo the
 * id is the only key to the tab's traces, so it carries 128 random bits (#38); shorter ids from older versions are
 * replaced.
 */
const KEY = 'jdl.labSession'
const MIN_LENGTH = 24

export function newLabSessionId(): string {
  return `tab-${crypto.randomUUID().replaceAll('-', '')}`
}

export function labSessionId(): string {
  let id = sessionStorage.getItem(KEY)
  if (!id || id.length < MIN_LENGTH) {
    id = newLabSessionId()
    sessionStorage.setItem(KEY, id)
  }
  return id
}
