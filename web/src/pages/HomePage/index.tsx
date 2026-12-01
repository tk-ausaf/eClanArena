import { Link } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { BRAND_NAME, displayUrl } from '../../app/brand';
import { formatDateTime } from '../../app/format';
import { useClans, useDashboard, usePlayerLeaderboard } from '../../api/hooks';
import { ClanCard } from '../../components/ClanCard';
import { ClanCrest } from '../../components/ClanCrest';
import { RoleBadges } from '../../components/badges';
import { ProblemMessage } from '../../components/ProblemMessage';
import { TournamentRow } from '../../components/TournamentRow';
import { EmptyState, Spinner, StatCard } from '../../components/ui';

function ClanGrid() {
  const clans = useClans({ sort: 'elo', size: 12, page: 0 });
  return (
    <section className="mt-8">
      <div className="mb-3 flex items-center justify-between">
        <h2 className="section-title mb-0">All clans</h2>
        <Link to="/clans" className="btn">
          Search clans
        </Link>
      </div>
      {clans.isPending ? <Spinner /> : clans.isError ? <ProblemMessage error={clans.error} /> : (
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {clans.data.items.map((c) => (
            <ClanCard key={c.id} clan={c} />
          ))}
        </div>
      )}
    </section>
  );
}

function PublicHome() {
  const top = usePlayerLeaderboard({ page: 0, size: 10 });
  return (
    <>
      <section className="rounded-2xl bg-gradient-to-br from-site-accent to-indigo-800 px-6 py-10 text-white">
        <h1 className="text-3xl font-extrabold">{BRAND_NAME}</h1>
        <p className="mt-2 max-w-xl text-white/90">Run eFootball clan tournaments, manage subteams and climb the global Elo leaderboard.</p>
        <div className="mt-5 flex gap-2">
          <Link to="/signup" className="rounded-lg bg-white px-4 py-2 font-semibold text-site-accent">
            Create a player account
          </Link>
          <Link to="/login" className="rounded-lg border border-white/50 px-4 py-2 font-semibold">
            Log in
          </Link>
        </div>
      </section>
      <ClanGrid />
      <section className="mt-8">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="section-title mb-0">Top players</h2>
          <Link to="/leaderboard" className="btn-link">
            Full leaderboard
          </Link>
        </div>
        <div className="card overflow-x-auto p-0">
          <table className="table">
            <tbody>
              {(top.data?.items ?? []).map((r) => (
                <tr key={r.user.id}>
                  <td className="w-10 font-semibold">{r.rank}</td>
                  <td>
                    <Link to={`/players/${r.user.username}`} className="font-medium hover:underline">
                      {r.user.displayName}
                    </Link>
                  </td>
                  <td className="text-site-muted">{r.clan?.name ?? '-'}</td>
                  <td className="text-right font-semibold">{Math.round(r.elo)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}

function PlayerHome() {
  const { me } = useAuth();
  const dash = useDashboard();
  if (dash.isPending) return <Spinner />;
  if (dash.isError) return <ProblemMessage error={dash.error} />;
  const d = dash.data;
  const nm = d.nextMatch;
  return (
    <>
      <h1 className="page-title">Hi {me?.displayName}</h1>
      <div className="mt-4 grid grid-cols-2 gap-3 md:grid-cols-4">
        <StatCard label="Your Elo" value={Math.round(d.stats.elo)} sub={d.stats.provisional ? 'provisional' : undefined} />
        <StatCard label="Global rank" value={d.stats.globalRank ? `#${d.stats.globalRank}` : '-'} />
        <StatCard label="Your clans" value={d.stats.clans} />
        <StatCard label="Matches due" value={d.stats.matchesDue} />
      </div>

      {nm ? (
        <section className="card mt-5 border-l-4 border-l-site-accent">
          <div className="text-xs font-semibold uppercase tracking-wide text-site-accent">Next match</div>
          <div className="mt-1 text-sm text-site-muted">
            {nm.tournament.name}, {nm.match.roundLabel}
          </div>
          <div className="mt-1 flex flex-wrap items-center gap-2 font-semibold">
            <span>{nm.match.home?.displayName ?? 'TBD'}</span>
            <span className="text-site-muted">vs</span>
            <span>{nm.match.away?.displayName ?? 'TBD'}</span>
            {nm.match.deadline ? <span className="ml-auto text-sm font-normal text-site-muted">Deadline {formatDateTime(nm.match.deadline)}</span> : null}
          </div>
          <div className="mt-2 flex flex-wrap items-center justify-between gap-2 text-sm">
            <span>
              {nm.myGameOrder && nm.opponentPlayer
                ? `You play game ${nm.myGameOrder} vs ${nm.opponentPlayer.displayName}`
                : nm.opponentPlayer
                  ? `You play ${nm.opponentPlayer.displayName}`
                  : 'Lineups not set yet'}
            </span>
            <Link to={`/${nm.tournament.clanSlug}/tournaments/${nm.tournament.slug}`} className="btn">
              View match
            </Link>
          </div>
        </section>
      ) : null}

      <section className="mt-6">
        <h2 className="section-title">Your clans</h2>
        {d.clans.length === 0 ? (
          <EmptyState>You're not in a clan yet. Request to join one below.</EmptyState>
        ) : (
          <div className="card divide-y divide-site-border p-0">
            {d.clans.map((m) => (
              <Link key={m.clanId} to={`/${m.clanSlug}`} className="flex items-center gap-3 px-4 py-3 hover:bg-gray-50">
                <ClanCrest name={m.clanName} logoUrl={m.logoUrl} theme={m.theme} size={32} />
                <div className="min-w-0 flex-1">
                  <div className="font-semibold">{m.clanName}</div>
                  <div className="truncate text-xs text-site-muted">{displayUrl(`/${m.clanSlug}`)}</div>
                </div>
                <RoleBadges roles={m.roles} />
                <span className="text-site-muted">›</span>
              </Link>
            ))}
          </div>
        )}
      </section>

      {d.openTournaments.length > 0 ? (
        <section className="mt-6">
          <h2 className="section-title">Open tournaments you can enter</h2>
          <div className="card py-0">
            {d.openTournaments.map((t) => (
              <TournamentRow key={t.id} t={t} showHost />
            ))}
          </div>
        </section>
      ) : null}

      <ClanGrid />
    </>
  );
}

export function HomePage() {
  const { me, loading } = useAuth();
  if (loading) return <Spinner />;
  return me ? <PlayerHome /> : <PublicHome />;
}
