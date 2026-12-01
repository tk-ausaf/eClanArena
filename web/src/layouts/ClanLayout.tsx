import { useEffect, useState, type CSSProperties, type ReactNode } from 'react';
import { Link, NavLink, Outlet, useNavigate, useOutletContext, useParams } from 'react-router-dom';
import { useAuth } from '../app/auth';
import { BRAND_NAME, displayUrl } from '../app/brand';
import { isReserved } from '../app/reserved';
import { isApiError } from '../api/client';
import { useClan, useLeaveClan, useWithdrawJoinRequest } from '../api/hooks';
import type { ClanDetail } from '../api/types';
import { ClanCrest } from '../components/ClanCrest';
import { JoinRequestDialog } from '../components/JoinRequestDialog';
import { NotFoundBlock, ProblemMessage } from '../components/ProblemMessage';
import { Confirm, Spinner } from '../components/ui';
import { themeVars } from '../theme/color';

export function useClanContext(): ClanDetail {
  return useOutletContext<ClanDetail>();
}

function JoinControls({ clan }: { clan: ClanDetail }) {
  const { me } = useAuth();
  const navigate = useNavigate();
  const [joinOpen, setJoinOpen] = useState(false);
  const [leaveOpen, setLeaveOpen] = useState(false);
  const [menu, setMenu] = useState(false);
  const withdraw = useWithdrawJoinRequest();
  const leave = useLeaveClan();

  if (clan.canManage) {
    return (
      <Link to={`/${clan.slug}/manage/requests`} className="rounded-lg bg-clan-secondary px-3 py-1.5 text-sm font-semibold text-clan-on-secondary">
        Manage
      </Link>
    );
  }
  if (clan.myRoles.length > 0 && me) {
    return (
      <div className="relative">
        <button className="rounded-lg bg-black/15 px-2.5 py-1.5 text-sm font-semibold" onClick={() => setMenu((m) => !m)} aria-label="More">
          •••
        </button>
        {menu ? (
          <div className="absolute right-0 z-20 mt-1 w-40 rounded-lg border border-site-border bg-white py-1 text-site-text shadow-lg">
            <button className="block w-full px-3 py-2 text-left text-sm text-site-danger hover:bg-gray-50" onClick={() => { setMenu(false); setLeaveOpen(true); }}>
              Leave clan
            </button>
          </div>
        ) : null}
        <Confirm
          open={leaveOpen}
          title={`Leave ${clan.name}?`}
          message="You'll lose your roles and subteam place. Your past results stay in history."
          confirmLabel="Leave clan"
          danger
          busy={leave.isPending}
          onClose={() => setLeaveOpen(false)}
          onConfirm={() => leave.mutate({ slug: clan.slug, userId: me.id }, { onSuccess: () => setLeaveOpen(false) })}
        />
      </div>
    );
  }
  if (clan.myRelation === 'PENDING' && clan.myRequestId) {
    const reqId = clan.myRequestId;
    return (
      <div className="flex items-center gap-2">
        <span className="rounded-lg bg-black/15 px-3 py-1.5 text-sm font-semibold">Request pending</span>
        <button className="text-sm underline" disabled={withdraw.isPending} onClick={() => withdraw.mutate({ slug: clan.slug, id: reqId })}>
          Withdraw
        </button>
      </div>
    );
  }
  if (clan.joinPolicy === 'INVITE_ONLY') return <span className="rounded-lg bg-black/15 px-3 py-1.5 text-sm">Invite only</span>;
  return (
    <>
      <button
        className="rounded-lg bg-clan-secondary px-3 py-1.5 text-sm font-semibold text-clan-on-secondary"
        onClick={() => (me ? setJoinOpen(true) : navigate(`/login?next=${encodeURIComponent(`/${clan.slug}`)}`))}
      >
        Request to join
      </button>
      <JoinRequestDialog clanSlug={clan.slug} clanName={clan.name} open={joinOpen} onClose={() => setJoinOpen(false)} />
    </>
  );
}

export function ClanLayout() {
  const { clanSlug = '' } = useParams();
  const reserved = isReserved(clanSlug);
  const q = useClan(reserved ? undefined : clanSlug);

  useEffect(() => {
    if (q.data) document.title = `${q.data.name} · ${BRAND_NAME}`;
  }, [q.data]);

  if (reserved) return <NotFoundBlock />;
  if (q.isPending) return <Spinner />;
  if (q.isError) {
    if (isApiError(q.error) && q.error.status === 404) return <NotFoundBlock what="clan" />;
    return <ProblemMessage error={q.error} />;
  }
  const clan = q.data;
  const style = themeVars(clan.theme) as unknown as CSSProperties;
  const tab = ({ isActive }: { isActive: boolean }) =>
    `whitespace-nowrap border-b-2 px-3 py-2 text-sm font-medium ${isActive ? 'border-clan-primary text-clan-700' : 'border-transparent text-site-muted hover:text-site-text'}`;

  return (
    <div style={style}>
      <section className="overflow-hidden rounded-2xl shadow-sm">
        <div className="bg-clan-primary px-4 py-5 text-clan-on-primary sm:px-6">
          <div className="flex items-start gap-4">
            <ClanCrest name={clan.name} logoUrl={clan.logoUrl} theme={clan.theme} size={64} />
            <div className="min-w-0 flex-1">
              <h1 className="truncate text-2xl font-extrabold">{clan.name}</h1>
              <p className="text-sm opacity-90">
                {displayUrl(`/${clan.slug}`)} · {clan.memberCount} members · Clan Elo {Math.round(clan.elo)}
              </p>
              {clan.bio ? <p className="mt-1 text-sm opacity-90">{clan.bio}</p> : null}
            </div>
            <div className="shrink-0">
              <JoinControls clan={clan} />
            </div>
          </div>
        </div>
        <div className="h-1.5 bg-clan-secondary" />
        <nav className="flex overflow-x-auto bg-white px-2">
          <NavLink end to={`/${clan.slug}`} className={tab}>
            Home
          </NavLink>
          <NavLink to={`/${clan.slug}/tournaments`} className={tab}>
            Tournaments
          </NavLink>
          <NavLink to={`/${clan.slug}/members`} className={tab}>
            Members
          </NavLink>
          <NavLink to={`/${clan.slug}/leaderboard`} className={tab}>
            Leaderboard
          </NavLink>
          {clan.canManage ? (
            <NavLink to={`/${clan.slug}/manage/requests`} className={tab}>
              Manage
            </NavLink>
          ) : null}
        </nav>
      </section>
      <div className="mt-5">
        <Outlet context={clan} />
      </div>
    </div>
  );
}

/** Sub-navigation shared by the four manage pages (C5-C8). */
export function ManageTabs({ clan, pending }: { clan: ClanDetail; pending?: number }) {
  const tab = ({ isActive }: { isActive: boolean }) =>
    `whitespace-nowrap rounded-md px-3 py-1.5 text-sm font-medium ${isActive ? 'bg-clan-primary text-clan-on-primary' : 'bg-white text-site-text hover:bg-clan-50'}`;
  return (
    <div className="mb-4 flex gap-2 overflow-x-auto">
      <NavLink to={`/${clan.slug}/manage/requests`} className={tab}>
        Requests{pending ? ` ${pending}` : ''}
      </NavLink>
      <NavLink to={`/${clan.slug}/manage/members`} className={tab}>
        Members
      </NavLink>
      <NavLink to={`/${clan.slug}/manage/teams`} className={tab}>
        Subteams
      </NavLink>
      <NavLink to={`/${clan.slug}/manage/settings`} className={tab}>
        Settings
      </NavLink>
    </div>
  );
}

/** Wraps manage pages: only Owners, Admins and the super admin may see them. */
export function RequireClanManager({ clan, children }: { clan: ClanDetail; children: ReactNode }) {
  if (!clan.canManage) return <ProblemMessage error={new Error('Only clan Owners and Admins can open this page.')} />;
  return <>{children}</>;
}
