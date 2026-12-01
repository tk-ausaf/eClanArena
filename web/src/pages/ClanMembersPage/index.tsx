import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useMembers, useSubteams } from '../../api/hooks';
import { useClanContext } from '../../layouts/ClanLayout';
import { ProvisionalTag, RoleBadges } from '../../components/badges';
import { Pagination } from '../../components/Pagination';
import { ProblemMessage } from '../../components/ProblemMessage';
import { useDebounced } from '../../components/UserPicker';
import { Avatar, Spinner } from '../../components/ui';

export function ClanMembersPage() {
  const clan = useClanContext();
  const [q, setQ] = useState('');
  const dq = useDebounced(q, 300);
  const [subteam, setSubteam] = useState('');
  const [page, setPage] = useState(0);
  const members = useMembers(clan.slug, { q: dq || undefined, subteam: subteam || undefined, page, size: 30 });
  const subteams = useSubteams(clan.slug);

  return (
    <div>
      <div className="flex flex-wrap items-center gap-3">
        <h2 className="text-lg font-bold">Members ({clan.memberCount})</h2>
        <input className="input max-w-[12rem]" placeholder="Search" value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} />
        <select className="input w-auto" value={subteam} onChange={(e) => { setSubteam(e.target.value); setPage(0); }} aria-label="Subteam">
          <option value="">All subteams</option>
          {(subteams.data ?? []).map((s) => (
            <option key={s.id} value={s.slug}>
              {s.name}
            </option>
          ))}
        </select>
      </div>
      <div className="card mt-3 overflow-x-auto p-0">
        {members.isPending ? (
          <Spinner />
        ) : members.isError ? (
          <ProblemMessage error={members.error} className="m-3" />
        ) : (
          <table className="table min-w-[520px]">
            <tbody>
              {members.data.items.map((m) => (
                <tr key={m.userId}>
                  <td className="pl-3">
                    <Link to={`/players/${m.username}`} className="flex items-center gap-2 font-medium hover:underline">
                      <Avatar name={m.displayName} url={m.avatarUrl} size={28} />
                      {m.displayName}
                    </Link>
                  </td>
                  <td>
                    <RoleBadges roles={m.roles} />
                  </td>
                  <td>
                    {m.subteam ? (
                      <Link to={`/${clan.slug}/teams/${m.subteam.slug}`} className="hover:underline">
                        {m.subteam.name}
                      </Link>
                    ) : (
                      '-'
                    )}
                  </td>
                  <td className="pr-3 text-right">
                    <span className="font-semibold tabular-nums">{Math.round(m.elo)}</span> {m.provisional ? <ProvisionalTag /> : null}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      {members.data ? <Pagination page={members.data.page} size={members.data.size} total={members.data.total} onPage={setPage} /> : null}
    </div>
  );
}
