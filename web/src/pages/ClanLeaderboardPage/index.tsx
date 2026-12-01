import { useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { useClanLeaderboard } from '../../api/hooks';
import { useClanContext } from '../../layouts/ClanLayout';
import { ProvisionalTag } from '../../components/badges';
import { ProblemMessage } from '../../components/ProblemMessage';
import { EmptyState, Spinner, Tabs } from '../../components/ui';

type Kind = 'players' | 'titles' | 'subteams';

export function ClanLeaderboardPage() {
  const clan = useClanContext();
  const [kind, setKind] = useState<Kind>('players');
  const lb = useClanLeaderboard(clan.slug, kind);

  let body: ReactNode = null;
  if (lb.isPending) body = <Spinner />;
  else if (lb.isError) body = <ProblemMessage error={lb.error} className="m-3" />;
  else {
    const d = lb.data;
    if (d.rows.length === 0) body = <div className="p-4"><EmptyState>No data yet.</EmptyState></div>;
    else if (d.type === 'players')
      body = (
        <table className="table min-w-[520px]">
          <thead>
            <tr>
              <th className="w-10 pl-3">#</th>
              <th>Player</th>
              <th>Subteam</th>
              <th className="text-right">Games</th>
              <th className="text-right">Elo</th>
              <th className="pr-3 text-right">Global</th>
            </tr>
          </thead>
          <tbody>
            {d.rows.map((r) => (
              <tr key={r.user.id}>
                <td className="pl-3 font-semibold">{r.rank ?? '-'}</td>
                <td>
                  <Link to={`/players/${r.user.username}`} className="font-medium hover:underline">
                    {r.user.displayName}
                  </Link>
                </td>
                <td>{r.subteamName ?? '-'}</td>
                <td className="text-right">{r.games}</td>
                <td className="text-right font-semibold">{Math.round(r.user.elo)}</td>
                <td className="pr-3 text-right">{r.user.provisional ? <ProvisionalTag /> : r.globalRank ? `#${r.globalRank}` : '-'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      );
    else if (d.type === 'titles')
      body = (
        <table className="table">
          <thead>
            <tr>
              <th className="pl-3">Player</th>
              <th className="text-right">Titles</th>
              <th className="pr-3 text-right">Runner-up</th>
            </tr>
          </thead>
          <tbody>
            {d.rows.map((r) => (
              <tr key={r.user.id}>
                <td className="pl-3">
                  <Link to={`/players/${r.user.username}`} className="font-medium hover:underline">
                    {r.user.displayName}
                  </Link>
                </td>
                <td className="text-right font-semibold">{r.titles}</td>
                <td className="pr-3 text-right">{r.runnerUps}</td>
              </tr>
            ))}
          </tbody>
        </table>
      );
    else
      body = (
        <table className="table min-w-[480px]">
          <thead>
            <tr>
              <th className="w-10 pl-3">#</th>
              <th>Subteam</th>
              <th className="text-center">P</th>
              <th className="text-center">W</th>
              <th className="text-center">D</th>
              <th className="text-center">L</th>
              <th className="text-center">GD</th>
              <th className="pr-3 text-right">Pts</th>
            </tr>
          </thead>
          <tbody>
            {d.rows.map((r, i) => (
              <tr key={r.subteamId}>
                <td className="pl-3 font-semibold">{i + 1}</td>
                <td>
                  <Link to={`/${clan.slug}/teams/${r.slug}`} className="font-medium hover:underline">
                    {r.name}
                  </Link>
                </td>
                <td className="text-center">{r.played}</td>
                <td className="text-center">{r.won}</td>
                <td className="text-center">{r.drawn}</td>
                <td className="text-center">{r.lost}</td>
                <td className="text-center">{r.goalDiff > 0 ? `+${r.goalDiff}` : r.goalDiff}</td>
                <td className="pr-3 text-right font-bold">{r.points}</td>
              </tr>
            ))}
          </tbody>
        </table>
      );
  }

  return (
    <div>
      <Tabs
        clan
        items={[
          { value: 'players', label: 'Players' },
          { value: 'titles', label: 'Titles' },
          { value: 'subteams', label: 'Subteams' },
        ]}
        value={kind}
        onChange={setKind}
      />
      <div className="card mt-3 overflow-x-auto p-0">{body}</div>
      {kind === 'players' ? <p className="mt-2 text-xs text-site-muted">Members only, ranked by Elo. Provisional players (under 5 rated games) are unranked.</p> : null}
    </div>
  );
}
