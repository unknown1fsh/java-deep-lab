/** One lab session id per browser tab: isolates this tab's trace stream from other tabs/users. */
const KEY = 'jdl.labSession'

export function labSessionId(): string {
  let id = sessionStorage.getItem(KEY)
  if (!id) {
    id = `tab-${crypto.randomUUID().slice(0, 8)}`
    sessionStorage.setItem(KEY, id)
  }
  return id
}
