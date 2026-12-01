import { createContext, useContext, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, isApiError } from '../api/client';
import type { ClanRole, Me } from '../api/types';

interface AuthState {
  me: Me | null;
  loading: boolean;
  isSuperAdmin: boolean;
  refresh: () => Promise<void>;
  /** clan roles of the current user in a given clan */
  rolesIn: (clanSlug: string) => ClanRole[];
}

const AuthContext = createContext<AuthState | null>(null);

async function fetchMe(): Promise<Me | null> {
  try {
    return await api<Me>('/me');
  } catch (e) {
    if (isApiError(e) && (e.status === 401 || e.status === 403)) return null;
    throw e;
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['me'], queryFn: fetchMe, staleTime: 60_000, retry: false });
  const me = q.data ?? null;
  const value: AuthState = {
    me,
    loading: q.isPending,
    isSuperAdmin: me?.globalRole === 'SUPER_ADMIN',
    refresh: async () => {
      await qc.invalidateQueries({ queryKey: ['me'] });
    },
    rolesIn: (slug) => me?.memberships.find((m) => m.clanSlug === slug)?.roles ?? [],
  };
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}

/** Only allow same-site relative redirect targets. */
export function safeNext(next: string | null | undefined, fallback = '/'): string {
  if (!next || !next.startsWith('/') || next.startsWith('//')) return fallback;
  return next;
}
