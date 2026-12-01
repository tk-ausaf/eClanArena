import { Link } from 'react-router-dom';
import { formatShortDate } from '../../app/format';
import { useClanLeaderboard, useClanResults, useClanTournaments, useSubteams } from '../../api/hooks';
import { useClanContext } from '../../layouts/ClanLayout';
import { TournamentRow } from '../../components/TournamentRow';
import { EmptyState, Spinner } from '../../components/ui';

export function ClanHomePage() {
  const clan = useClanContext();
  const tournaments = useClanTournaments(clan.slug, 'active');
  const subteams = useSubteams(clan.slug);
  const top = useClanLeaderboard(clan.slug, 'players', 5);
  const results = useClanResults(clan.slug, 5);

  return (
    <div className="space-y-5">
      <section className="card">
        <div className="mb-1 flex flex-wrap items-center justify-between gap-2">
          <h2 className="section-title mb-0">Ongoing and upcoming tournaments</h2>
          {clan.canHost ? (
            <Link to={`/${clan.slug}/tournaments/new`} className="btn-clan">
              + Create tournament
            </Link>
          ) : null}
        </div>
        {tournaments.isPending ? (
          <Spinner />
        ) : (tournaments.data ?? []).length === 0 ? (
          <EmptyState>No active tournaments.</EmptyState>
        ) : (
          (tournaments.data ?? []).map((t) => <TournamentRow key={t.id} t={t} />)
        )}
      </section>

      <div className="grid gap-5 md:grid-cols-2">
        <section className="card">
          <h2 className="section-title">Subteams</h2>
          {(subteams.data ?? []).length === 0 ? (
            <p className="text-sm text-site-muted">No subteams yet.</p>
          ) : (
            <ul className="divide-y divide-site-border">
              {(subteams.data ?? []).map((s) => (
                <li key={s.id} className="flex items-center gap-2 py-2 text-sm">
                  <span className="h-3 w-3 rounded-sm bg-clan-primary" />
                  <Link to={`/${clan.slug}/teams/${s.slug}`} className="flex-1 font-medium hover:underline">
                    {s.name}
                  </Link>
                  <span className="text-site-muted">{s.captains.map((c) => c.displayName).join(', ') || 'No captain'}</span>
                  <span className="w-6 text-right">{s.memberCount}</span>
                </li>
              ))}
            </ul>
          )}
        </section>
        <section className="card">
          <h2 className="section-title">Top players</h2>
          {top.data?.type === 'players' && top.data.rows.length > 0 ? (
            <ol className="space-y-1 text-sm">
              {top.data.rows.map((r, i) => (
                <li key={r.user.id} className="flex items-center gap-2">
                  <span className="w-5 font-semibold">{r.rank ?? i + 1}</span>
                  <Link to={`/players/${r.user.username}`} className="flex-1 hover:underline">
                    {r.user.displayName}
                  </Link>
                  <span className="font-semibold tabular-nums">{Math.round(r.user.elo)}</span>
                </li>
              ))}
            </ol>
          ) : (
            <p className="text-sm text-site-muted">No rated players yet.</p>
          )}
          <Link to={`/${clan.slug}/leaderboard`} className="btn mt-3">
            Full leaderboard
          </Link>
        </section>
      </div>

      <section className="card">
        <h2 className="section-title">Recent results</h2>
        {(results.data ?? []).length === 0 ? (
          <p className="text-sm text-site-muted">No results yet.</p>
        ) : (
          <ul className="divide-y divide-site-border text-sm">
            {(results.data ?? []).map((r) => (
              <li key={r.matchId} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2">
                <Link to={`/${r.clanSlug}/tournaments/${r.tournamentSlug}`} className="w-40 truncate text-site-muted hover:underline">
                  {r.tournamentName} {r.roundLabel}
                </Link>
                <span className="flex-1 font-medium">
                  {r.home} {r.homeScore}-{r.awayScore} {r.away}
                </span>
                <span className="text-site-muted">{formatShortDate(r.recordedAt, clan.timezone)}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
