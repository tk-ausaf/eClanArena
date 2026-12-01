import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { formatDate, formatShortDate, PLATFORM_LABEL, signed } from '../../app/format';
import { isApiError } from '../../api/client';
import { usePlayer, usePlayerGames, useRatingHistory } from '../../api/hooks';
import { ClanCrest } from '../../components/ClanCrest';
import { EloChart } from '../../components/EloChart';
import { Pagination } from '../../components/Pagination';
import { NotFoundBlock, ProblemMessage } from '../../components/ProblemMessage';
import { ProvisionalTag, RoleBadges } from '../../components/badges';
import { Avatar, EmptyState, Spinner } from '../../components/ui';

export function PlayerProfilePage() {
  const { username = '' } = useParams();
  const { me } = useAuth();
  const p = usePlayer(username);
  const history = useRatingHistory(username);
  const [page, setPage] = useState(0);
  const games = usePlayerGames(username, page);

  if (p.isPending) return <Spinner />;
  if (p.isError) return isApiError(p.error) && p.error.status === 404 ? <NotFoundBlock what="player" /> : <ProblemMessage error={p.error} />;
  const pl = p.data;
  const isMe = me?.id === pl.id;

  return (
    <div className="space-y-5">
      <section className="card flex flex-wrap items-start gap-4">
        <Avatar name={pl.displayName} url={pl.avatarUrl} size={72} />
        <div className="min-w-0 flex-1">
          <h1 className="text-2xl font-bold">
            {pl.displayName} <span className="text-base font-normal text-site-muted">@{pl.username}</span>
          </h1>
          <p className="text-sm text-site-muted">
            {pl.platform ? PLATFORM_LABEL[pl.platform] : 'Platform not set'}
            {pl.efootballId ? ` · ${pl.efootballId}` : ''} · Joined {formatDate(pl.joinedAt)}
          </p>
          <div className="mt-2 flex flex-wrap gap-x-5 gap-y-1 text-sm">
            <span>
              Elo <b>{Math.round(pl.elo.rating)}</b> {pl.elo.provisional ? <ProvisionalTag /> : null}
            </span>
            <span>Global {pl.globalRank ? <b>#{pl.globalRank}</b> : '-'}</span>
            <span>
              Played <b>{pl.record.played}</b>
            </span>
            <span>
              W <b>{pl.record.won}</b> D <b>{pl.record.drawn}</b> L <b>{pl.record.lost}</b>
            </span>
          </div>
        </div>
        {isMe ? (
          <Link to="/settings" className="btn">
            Edit profile
          </Link>
        ) : null}
      </section>

      <section className="card">
        <h2 className="section-title">Elo over time</h2>
        {history.data ? <EloChart points={history.data} /> : <Spinner />}
      </section>

      <section className="grid gap-5 md:grid-cols-2">
        <div className="card">
          <h2 className="section-title">Clans</h2>
          {pl.clans.length === 0 ? (
            <p className="text-sm text-site-muted">Not in a clan.</p>
          ) : (
            <ul className="space-y-2">
              {pl.clans.map((c) => (
                <li key={c.slug} className="flex flex-wrap items-center gap-2">
                  <ClanCrest name={c.name} logoUrl={c.logoUrl} theme={c.theme} size={24} />
                  <Link to={`/${c.slug}`} className="font-medium hover:underline">
                    {c.name}
                  </Link>
                  <RoleBadges roles={c.roles} />
                  {c.subteamName ? <span className="text-xs text-site-muted">{c.subteamName}</span> : null}
                </li>
              ))}
            </ul>
          )}
        </div>
        <div className="card">
          <h2 className="section-title">Titles</h2>
          {pl.titles.length === 0 ? (
            <p className="text-sm text-site-muted">No titles yet.</p>
          ) : (
            <ul className="space-y-1 text-sm">
              {pl.titles.map((t) => (
                <li key={t.tournamentId}>
                  <Link to={`/${t.clanSlug}/tournaments/${t.tournamentSlug}`} className="hover:underline">
                    {t.placement === 'WINNER' ? '🏆' : '🥈'} {t.tournamentName}
                  </Link>
                  <span className="text-site-muted">, {t.placement === 'WINNER' ? 'winner' : 'runner-up'}</span>
                </li>
              ))}
            </ul>
          )}
        </div>
      </section>

      <section className="card overflow-x-auto">
        <h2 className="section-title">Recent games</h2>
        {!games.data ? (
          <Spinner />
        ) : games.data.items.length === 0 ? (
          <EmptyState>No games yet.</EmptyState>
        ) : (
          <>
            <table className="table min-w-[560px]">
              <tbody>
                {games.data.items.map((g) => (
                  <tr key={`${g.matchId}-${g.playedAt}`}>
                    <td className="whitespace-nowrap text-site-muted">{formatShortDate(g.playedAt)}</td>
                    <td>
                      <Link to={`/${g.clanSlug}/tournaments/${g.tournamentSlug}`} className="hover:underline">
                        {g.tournamentName} {g.roundLabel}
                      </Link>
                    </td>
                    <td>
                      vs{' '}
                      <Link to={`/players/${g.opponent.username}`} className="hover:underline">
                        {g.opponent.displayName}
                      </Link>
                      {g.opponent.clanName ? <span className="text-site-muted"> ({g.opponent.clanName})</span> : null}
                    </td>
                    <td className={`font-semibold ${g.outcome === 'W' ? 'text-emerald-700' : g.outcome === 'L' ? 'text-red-700' : ''}`}>
                      {g.outcome} {g.goalsFor}-{g.goalsAgainst}
                    </td>
                    <td className="text-right tabular-nums">{g.eloDelta !== null ? signed(g.eloDelta) : ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination page={games.data.page} size={games.data.size} total={games.data.total} onPage={setPage} />
          </>
        )}
      </section>
    </div>
  );
}
