import { useEffect, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../app/auth';
import { BRAND_NAME } from '../app/brand';
import { ProfileGate } from '../app/guards';
import { relativeTime } from '../app/format';
import { useLogout, useMarkRead, useNotifications, useUnreadCount } from '../api/hooks';
import { useNotificationStream } from '../api/notificationStream';
import { Avatar } from '../components/ui';

function useClickOutside(onOutside: () => void) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const h = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) onOutside();
    };
    document.addEventListener('mousedown', h);
    return () => document.removeEventListener('mousedown', h);
  }, [onOutside]);
  return ref;
}

function Bell() {
  const [open, setOpen] = useState(false);
  // live updates over Server-Sent Events; polling only while the stream keeps failing
  const live = useNotificationStream(true);
  const unread = useUnreadCount(true, live.fallback);
  const list = useNotifications(false, 0, 8, open);
  const markRead = useMarkRead();
  const navigate = useNavigate();
  const ref = useClickOutside(() => setOpen(false));
  const count = unread.data?.unread ?? 0;

  return (
    <div className="relative" ref={ref}>
      <button className="relative rounded-full p-2 hover:bg-gray-100" aria-label={`Notifications, ${count} unread`} onClick={() => setOpen((o) => !o)}>
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden>
          <path d="M18 8a6 6 0 1 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" />
          <path d="M13.7 21a2 2 0 0 1-3.4 0" />
        </svg>
        {count > 0 ? (
          <span className="absolute -right-0.5 -top-0.5 min-w-[18px] rounded-full bg-site-danger px-1 text-center text-[11px] font-bold leading-[18px] text-white">
            {count > 99 ? '99+' : count}
          </span>
        ) : null}
      </button>
      {open ? (
        <div className="absolute right-0 z-40 mt-2 w-80 max-w-[calc(100vw-2rem)] rounded-xl border border-site-border bg-white shadow-xl">
          <div className="flex items-center justify-between border-b border-site-border px-3 py-2">
            <span className="text-sm font-semibold">Notifications</span>
            <Link to="/notifications" className="btn-link" onClick={() => setOpen(false)}>
              See all
            </Link>
          </div>
          <ul className="max-h-96 overflow-y-auto">
            {(list.data?.items ?? []).map((n) => (
              <li key={n.id}>
                <button
                  className={`flex w-full items-start gap-2 px-3 py-2 text-left text-sm hover:bg-gray-50 ${n.read ? 'text-site-muted' : ''}`}
                  onClick={() => {
                    if (!n.read) markRead.mutate(n.id);
                    setOpen(false);
                    if (n.link) navigate(n.link);
                  }}
                >
                  <span className={`mt-1.5 h-2 w-2 shrink-0 rounded-full ${n.read ? 'bg-transparent' : 'bg-site-accent'}`} />
                  <span className="flex-1">{n.text}</span>
                  <span className="shrink-0 text-xs text-site-muted">{relativeTime(n.createdAt)}</span>
                </button>
              </li>
            ))}
            {list.data && list.data.items.length === 0 ? <li className="px-3 py-6 text-center text-sm text-site-muted">You're all caught up.</li> : null}
          </ul>
        </div>
      ) : null}
    </div>
  );
}

function AvatarMenu() {
  const { me, isSuperAdmin } = useAuth();
  const [open, setOpen] = useState(false);
  const logout = useLogout();
  const navigate = useNavigate();
  const ref = useClickOutside(() => setOpen(false));
  if (!me) return null;
  return (
    <div className="relative" ref={ref}>
      <button className="flex items-center gap-1 rounded-full p-0.5 hover:bg-gray-100" onClick={() => setOpen((o) => !o)} aria-label="Account menu">
        <Avatar name={me.displayName} url={me.avatarUrl} size={32} />
        <span className="hidden text-xs sm:inline">▾</span>
      </button>
      {open ? (
        <div className="absolute right-0 z-40 mt-2 w-48 rounded-xl border border-site-border bg-white py-1 shadow-xl" onClick={() => setOpen(false)}>
          <div className="border-b border-site-border px-3 py-2 text-sm">
            <div className="font-semibold">{me.displayName}</div>
            <div className="text-xs text-site-muted">@{me.username}</div>
          </div>
          <Link className="block px-3 py-2 text-sm hover:bg-gray-50" to={`/players/${me.username}`}>
            Profile
          </Link>
          <Link className="block px-3 py-2 text-sm hover:bg-gray-50" to="/settings">
            Settings
          </Link>
          {isSuperAdmin ? (
            <Link className="block px-3 py-2 text-sm text-site-danger hover:bg-gray-50" to="/admin/clans">
              Admin
            </Link>
          ) : null}
          <button
            className="block w-full px-3 py-2 text-left text-sm hover:bg-gray-50"
            onClick={() => logout.mutate(undefined, { onSettled: () => navigate('/') })}
          >
            Log out
          </button>
        </div>
      ) : null}
    </div>
  );
}

function VerifyBanner() {
  const { me } = useAuth();
  if (!me || me.emailVerified || !me.email) return null;
  return (
    <div className="bg-amber-50 px-4 py-2 text-center text-xs text-amber-900">
      Verify your email to join clans and enter tournaments. Check your inbox for the link.
    </div>
  );
}

export function SiteLayout() {
  const { me, loading } = useAuth();
  const loc = useLocation();
  useEffect(() => {
    document.title = BRAND_NAME;
  }, [loc.pathname]);
  const navCls = ({ isActive }: { isActive: boolean }) =>
    `rounded-md px-2 py-1 text-sm font-medium ${isActive ? 'bg-site-accent-soft text-site-accent' : 'text-site-muted hover:text-site-text'}`;
  const next = encodeURIComponent(loc.pathname + loc.search);

  return (
    <div className="flex min-h-screen flex-col">
      <header className="sticky top-0 z-30 border-b border-site-border bg-white/95 backdrop-blur">
        <div className="mx-auto flex h-14 max-w-6xl items-center gap-3 px-4">
          <Link to="/" className="flex items-center gap-2 font-extrabold tracking-tight">
            <img src="/favicon.svg" alt="" className="h-7 w-7" />
            <span className="hidden sm:inline">{BRAND_NAME}</span>
          </Link>
          <nav className="flex items-center gap-1">
            <NavLink to="/clans" className={navCls}>
              Clans
            </NavLink>
            <NavLink to="/leaderboard" className={navCls}>
              Leaderboard
            </NavLink>
          </nav>
          <div className="ml-auto flex items-center gap-2">
            {loading ? null : me ? (
              <>
                <Bell />
                <AvatarMenu />
              </>
            ) : (
              <>
                <Link to={`/login?next=${next}`} className="btn">
                  Log in
                </Link>
                <Link to="/signup" className="btn-primary hidden sm:inline-flex">
                  Sign up
                </Link>
              </>
            )}
          </div>
        </div>
        <VerifyBanner />
      </header>
      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-6">
        <ProfileGate>
          <Outlet />
        </ProfileGate>
      </main>
      <footer className="border-t border-site-border py-4 text-center text-xs text-site-muted">
        {BRAND_NAME} · eFootball clan platform
      </footer>
    </div>
  );
}
