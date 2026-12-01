import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useClans, type ClanListParams } from '../../api/hooks';
import type { ClanSummary } from '../../api/types';
import { ClanCrest } from '../../components/ClanCrest';
import { ProblemMessage } from '../../components/ProblemMessage';
import { useDebounced } from '../../components/UserPicker';
import { EmptyState, Spinner } from '../../components/ui';

const SIZE = 20;

/** P5. "Load more" accumulates pages client-side. */
export function ClanDirectoryPage() {
  const [q, setQ] = useState('');
  const dq = useDebounced(q, 300);
  const [sort, setSort] = useState<NonNullable<ClanListParams['sort']>>('elo');
  const [accepting, setAccepting] = useState(false);
  const [page, setPage] = useState(0);
  const [rows, setRows] = useState<ClanSummary[]>([]);
  const query = useClans({ q: dq || undefined, sort, accepting: accepting || undefined, page, size: SIZE });

  useEffect(() => {
    setPage(0);
    setRows([]);
  }, [dq, sort, accepting]);

  useEffect(() => {
    const data = query.data;
    if (!data || query.isPlaceholderData) return;
    const items = data.items;
    setRows((prev) => (data.page === 0 ? items : [...prev.filter((p) => !items.some((i) => i.id === p.id)), ...items]));
  }, [query.data, query.isPlaceholderData]);

  const total = query.data?.total ?? 0;

  return (
    <div>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="page-title">Clans</h1>
        <input className="input max-w-xs" placeholder="Search clans" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search clans" />
      </div>
      <div className="mt-3 flex flex-wrap items-center gap-4 text-sm">
        <label className="flex items-center gap-2">
          Sort
          <select className="input w-auto py-1" value={sort} onChange={(e) => setSort(e.target.value as typeof sort)}>
            <option value="elo">Clan Elo</option>
            <option value="members">Members</option>
            <option value="name">Name</option>
            <option value="new">Newest</option>
          </select>
        </label>
        <label className="flex items-center gap-2">
          <input type="checkbox" checked={accepting} onChange={(e) => setAccepting(e.target.checked)} /> Accepting members
        </label>
      </div>

      <div className="card mt-4 overflow-x-auto p-0">
        {query.isPending && rows.length === 0 ? (
          <Spinner />
        ) : query.isError ? (
          <ProblemMessage error={query.error} className="m-3" />
        ) : rows.length === 0 ? (
          <div className="p-4">
            <EmptyState>No clans match.</EmptyState>
          </div>
        ) : (
          <table className="table min-w-[520px]">
            <thead>
              <tr>
                <th className="w-10">#</th>
                <th>Clan</th>
                <th className="text-right">Members</th>
                <th className="text-right">Clan Elo</th>
                <th className="text-right">Titles</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {rows.map((c, i) => (
                <tr key={c.id} style={{ boxShadow: `inset 4px 0 0 ${c.theme.primary}` }}>
                  <td className="pl-3 font-semibold">{i + 1}</td>
                  <td>
                    <Link to={`/${c.slug}`} className="flex items-center gap-2 font-medium hover:underline">
                      <ClanCrest name={c.name} logoUrl={c.logoUrl} theme={c.theme} size={28} />
                      {c.name}
                    </Link>
                  </td>
                  <td className="text-right">{c.memberCount}</td>
                  <td className="text-right font-semibold">{Math.round(c.elo)}</td>
                  <td className="text-right">{c.titles}</td>
                  <td className="text-right">
                    <Link to={`/${c.slug}`} className="btn">
                      View
                    </Link>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      {rows.length < total ? (
        <div className="mt-3 text-center">
          <button className="btn" disabled={query.isFetching} onClick={() => setPage((p) => p + 1)}>
            Load more
          </button>
        </div>
      ) : null}
    </div>
  );
}
