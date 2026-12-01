import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from './auth';
import { Spinner } from '../components/ui';

export function RequireAuth({ children }: { children: ReactNode }) {
  const { me, loading } = useAuth();
  const loc = useLocation();
  if (loading) return <Spinner />;
  if (!me) {
    const next = encodeURIComponent(loc.pathname + loc.search);
    return <Navigate to={`/login?next=${next}`} replace />;
  }
  return <>{children}</>;
}

export function RequireSuperAdmin({ children }: { children: ReactNode }) {
  const { me, loading, isSuperAdmin } = useAuth();
  const loc = useLocation();
  if (loading) return <Spinner />;
  if (!me) return <Navigate to={`/login?next=${encodeURIComponent(loc.pathname)}`} replace />;
  if (!isSuperAdmin) return <Navigate to="/" replace />;
  return <>{children}</>;
}

/** Sends players who have not completed their profile to /welcome once, keeping the deep link. */
export function ProfileGate({ children }: { children: ReactNode }) {
  const { me } = useAuth();
  const loc = useLocation();
  const exempt = ['/welcome', '/settings', '/login', '/signup', '/reset-password'];
  if (me && !me.profileCompleted && !exempt.some((p) => loc.pathname.startsWith(p)) && !loc.pathname.startsWith('/invite/')) {
    return <Navigate to={`/welcome?next=${encodeURIComponent(loc.pathname + loc.search)}`} replace />;
  }
  return <>{children}</>;
}
