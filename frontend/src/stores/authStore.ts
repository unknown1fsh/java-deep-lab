import { create } from 'zustand'
import type { Actor } from '@/types/laboratory'

interface CachedToken {
  token: string
  expiresAt: number
}

/**
 * Demo-user access tokens, kept IN MEMORY only (never localStorage): a lab tab that is closed forgets them.
 * Tokens are short-lived (15 min); we refresh a minute early.
 */
interface AuthState {
  tokens: Partial<Record<Actor, CachedToken>>
  setToken: (actor: Actor, token: string, expiresInSeconds: number) => void
  validToken: (actor: Actor) => string | null
  clear: () => void
}

export const useAuthStore = create<AuthState>((set, get) => ({
  tokens: {},
  setToken: (actor, token, expiresInSeconds) =>
    set((s) => ({ tokens: { ...s.tokens, [actor]: { token, expiresAt: Date.now() + (expiresInSeconds - 60) * 1000 } } })),
  validToken: (actor) => {
    const cached = get().tokens[actor]
    return cached && cached.expiresAt > Date.now() ? cached.token : null
  },
  clear: () => set({ tokens: {} }),
}))
