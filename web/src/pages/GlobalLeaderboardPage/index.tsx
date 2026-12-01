import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { PLATFORM_LABEL } from '../../app/format';
import { useClans, useGlobalClanLeaderboard, usePlayerLeaderboard } from '../../api/hooks';
import { ClanCrest } from '../../components/ClanCrest';
import { Pagination } from '../../components/Pagination';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Spinner, Tabs } from '../../components/ui';

const SIZE = 20;

function PlayersTab() {
  const { me } = useAuth();
  const [platform, setPlatform] = useState('');
  const [clan, setClan] = useState('');
  const [page, setPage] = useState(0);
  const [findMe, setFindMe] = useState(false);
  const clans = useClans({ sort: 'name', size: 100, page: 0 });
  const lb = usePlayerLeaderboard({ platform: platform || undefined, clan: clan || undefined, page, size: SIZE });
  const meRow = useRef<HTMLTableRowElement>(null);

  useEffect(() => {
    if (findMe && meRow.current) {
      meRow.current.scrollIntoView({ behavior: 'smooth', block: 'center' });
      setFindMe(false);
    }
  }, [findMe, lb.data]);

  return (
    <>
      <div className="mt-3 flex flex-wrap items-center gap-3 text-sm">
        <label className="flex items-center gap-2">
          Platform
          <select className="input w-auto py-1" value={platform} onChange={(e) => { setPlatform(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {Object.entries(PLATFORM_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </label>
        <label className="flex items-center gap-2">
          Clan
          <select className="input w-auto max-w-[12rem] py-1" value={clan} onChange={(e) => { setClan(e.target.value); setPage(0); }}>
            <option value="">All</option>
            {(clans.data?.items ?? []).map((c) => (
              <option key={c.id} value={c.slug}>
                {c.name}
              </option>
            ))}
          </select>
        </label>
        {me && lb.data?.me?.page !== null && lb.data?.me?.page !== undefined ? (
          <button
            className="btn"
            onClick={() => {
              const p = lb.data?.me?.page;
              if (p !== null && p !== undefined) setPage(p);
              setFindMe(true);
            }}
          >
            Find me
          </button>
        ) : null}
      </div>
      <div className="card mt-3 overflow-x-auto p-0">
        {lb.isPending ? (
          <Spinner />
        ) : lb.isError ? (
          <ProblemMessage error={lb.error} className="m-3" />
        ) : (
          <table className="table min-w-[560px]">
            <thead>
              <tr>
                <th className="w-10 pl-3">#</th>
                <th>Player</th>
                <th>Clan</th>
                <th>Platform</th>
                <th className="text-right">Games</th>
                <th className="pr-3 text-right">Elo</th>
              </tr>
            </thead>
            <tbody>
              {lb.data.items.map((r) => {
                const mine = r.user.id === me?.id;
                return (
                  <tr key={r.user.id} ref={mine ? meRow : undefined} className={mine ? 'bg-site-accent-soft' : undefined}>
                    <td className="pl-3 font-semibold">{r.rank}</td>
                    <td>
                      <Link to={`/players/${r.user.username}`} className="font-medium hover:underline">
                        {r.user.displayName}
                      </Link>
                      {mine ? <span className="ml-2 text-xs text-site-accent">you</span> : null}
                    </td>
                    <td>
                      {r.clan ? (
                        <span className="inline-flex items-center gap-1.5">
                          <span className="h-2.5 w-2.5 rounded-full" style={{ background: r.clan.primary }} />
                          <Link to={`/${r.clan.slug}`} className="hover:underline">
                            {r.clan.name}
                          </Link>
                          {r.extraClans > 0 ? <span className="rounded bg-gray-100 px-1 text-xs">+{r.extraClans}</span> : null}
                        </span>
                      ) : (
                        '-'
                      )}
                    </td>
                    <td>{r.platform ? PLATFORM_LABEL[r.platform] : '-'}</td>
                    <td className="text-right">{r.games}</td>
                    <td className="pr-3 text-right font-semibold">{Math.round(r.elo)}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </div>
      <p className="mt-2 text-xs text-site-muted">Players with fewer than 5 rated games are provisional and not ranked.</p>
      {lb.data ? <Pagination page={lb.data.page} size={lb.data.size} total={lb.data.total} onPage={setPage} /> : null}
    </>
  );
}

function ClansTab() {
  const [page, setPage] = useState(0);
  const lb = useGlobalClanLeaderboard(page, SIZE);
  return (
    <>
      <div className="card mt-3 overflow-x-auto p-0">
        {lb.isPending ? (
          <Spinner />
        ) : lb.isError ? (
          <ProblemMessage error={lb.error} className="m-3" />
        ) : (
          <table className="table min-w-[480px]">
            <thead>
              <tr>
                <th className="w-10 pl-3">#</th>
                <th>Clan</th>
                <th className="text-right">Members</th>
                <th className="text-right">Clan matches</th>
                <th className="pr-3 text-right">Clan Elo</th>
              </tr>
            </thead>
            <tbody>
              {lb.data.items.map((r) => (
                <tr key={r.clan.id}>
                  <td className="pl-3 font-semibold">{r.rank}</td>
                  <td>
                    <Link to={`/${r.clan.slug}`} className="flex items-center gap-2 font-medium hover:underline">
                      <ClanCrest name={r.clan.name} logoUrl={r.clan.logoUrl} theme={r.clan.theme} size={24} />
                      {r.clan.name}
                    </Link>
                  </td>
                  <td className="text-right">{r.members}</td>
                  <td className="text-right">{r.matches}</td>
                  <td className="pr-3 text-right font-semibold">{Math.round(r.elo)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      {lb.data ? <Pagination page={lb.data.page} size={lb.data.size} total={lb.data.total} onPage={setPage} /> : null}
    </>
  );
}

export function GlobalLeaderboardPage() {
  const [tab, setTab] = useState<'players' | 'clans'>('players');
  return (
    <div>
      <h1 className="page-title">Leaderboard</h1>
      <div className="mt-3">
        <Tabs items={[{ value: 'players', label: 'Players' }, { value: 'clans', label: 'Clans' }]} value={tab} onChange={setTab} />
      </div>
      {tab === 'players' ? <PlayersTab /> : <ClansTab />}
    </div>
  );
}
