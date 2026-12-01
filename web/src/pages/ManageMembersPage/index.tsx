import { useState } from 'react';
import { useAuth } from '../../app/auth';
import {
  useAddMember, useMembers, useRemoveMember, useSetMemberSubteam, useSetRoles, useSubteams, useTransferOwnership, useUpdateSubteam,
} from '../../api/hooks';
import type { Member } from '../../api/types';
import { ManageTabs, RequireClanManager, useClanContext } from '../../layouts/ClanLayout';
import { Pagination } from '../../components/Pagination';
import { ProblemMessage } from '../../components/ProblemMessage';
import { useDebounced } from '../../components/UserPicker';
import { Avatar, Confirm, Spinner } from '../../components/ui';

type Pending = { kind: 'remove' | 'transfer'; member: Member } | null;

export function ManageMembersPage() {
  const clan = useClanContext();
  const { isSuperAdmin } = useAuth();
  const isOwner = clan.myRoles.includes('OWNER') || isSuperAdmin;
  const [q, setQ] = useState('');
  const dq = useDebounced(q, 300);
  const [page, setPage] = useState(0);
  const members = useMembers(clan.slug, { q: dq || undefined, page, size: 30 });
  const subteams = useSubteams(clan.slug);
  const setRoles = useSetRoles(clan.slug);
  const setSubteam = useSetMemberSubteam(clan.slug);
  const remove = useRemoveMember(clan.slug);
  const transfer = useTransferOwnership(clan.slug);
  const updateSubteam = useUpdateSubteam(clan.slug);
  const add = useAddMember(clan.slug);
  const [menuFor, setMenuFor] = useState<string | null>(null);
  const [pending, setPending] = useState<Pending>(null);
  const [newMember, setNewMember] = useState('');

  const toggle = (m: Member, role: 'ADMIN' | 'HOST') => {
    const current = m.roles.filter((r): r is 'ADMIN' | 'HOST' => r === 'ADMIN' || r === 'HOST');
    const next = current.includes(role) ? current.filter((r) => r !== role) : [...current, role];
    setRoles.mutate({ userId: m.userId, roles: next });
  };

  const makeCaptain = (m: Member) => {
    if (!m.subteam) return;
    const st = subteams.data?.find((s) => s.id === m.subteam?.id);
    if (!st) return;
    const ids = st.captains.map((c) => c.id);
    if (!ids.includes(m.userId)) updateSubteam.mutate({ team: st.slug, captainIds: [...ids, m.userId] });
  };

  const error = setRoles.error || setSubteam.error || remove.error || transfer.error || updateSubteam.error || add.error;

  return (
    <RequireClanManager clan={clan}>
      <ManageTabs clan={clan} />
      <div className="card">
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h2 className="section-title mb-0">Members and roles</h2>
          <input className="input max-w-[14rem]" placeholder="Search" value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} />
        </div>
        <ProblemMessage error={error} className="mb-2" />
        {members.isPending ? (
          <Spinner />
        ) : members.isError ? (
          <ProblemMessage error={members.error} />
        ) : (
          <div className="overflow-x-auto">
            <table className="table min-w-[640px]">
              <thead>
                <tr>
                  <th>Player</th>
                  <th>Roles</th>
                  <th>Subteam</th>
                  <th className="text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {members.data.items.map((m) => {
                  const owner = m.roles.includes('OWNER');
                  return (
                    <tr key={m.userId}>
                      <td>
                        <span className="flex items-center gap-2">
                          <Avatar name={m.displayName} url={m.avatarUrl} size={28} />
                          <span className="font-medium">{m.displayName}</span>
                        </span>
                      </td>
                      <td>
                        {owner ? (
                          <span className="rounded-full bg-amber-100 px-2 py-0.5 text-xs font-medium text-amber-900">Owner</span>
                        ) : (
                          <span className="flex gap-3 text-sm">
                            <label className="flex items-center gap-1" title={isOwner ? undefined : 'Only the Owner can grant Admin'}>
                              <input type="checkbox" checked={m.roles.includes('ADMIN')} disabled={!isOwner || setRoles.isPending} onChange={() => toggle(m, 'ADMIN')} /> Admin
                            </label>
                            <label className="flex items-center gap-1">
                              <input type="checkbox" checked={m.roles.includes('HOST')} disabled={setRoles.isPending} onChange={() => toggle(m, 'HOST')} /> Host
                            </label>
                            {m.roles.includes('CAPTAIN') ? <span className="text-xs text-sky-800">Captain</span> : null}
                          </span>
                        )}
                      </td>
                      <td>
                        <select
                          className="input w-auto py-1"
                          value={m.subteam?.id ?? ''}
                          onChange={(e) => setSubteam.mutate({ userId: m.userId, subteamId: e.target.value || null })}
                        >
                          <option value="">None</option>
                          {(subteams.data ?? []).map((s) => (
                            <option key={s.id} value={s.id}>
                              {s.name}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td className="relative text-right">
                        <button className="btn px-2" onClick={() => setMenuFor(menuFor === m.userId ? null : m.userId)} aria-label="Member actions">
                          ⋯
                        </button>
                        {menuFor === m.userId ? (
                          <div className="absolute right-2 z-20 mt-1 w-48 rounded-lg border border-site-border bg-white py-1 text-left shadow-lg" onClick={() => setMenuFor(null)}>
                            <button className="block w-full px-3 py-2 text-sm hover:bg-gray-50 disabled:text-site-muted" disabled={!m.subteam || m.roles.includes('CAPTAIN')} onClick={() => makeCaptain(m)}>
                              Make captain{m.subteam ? ` of ${m.subteam.name}` : ' (needs subteam)'}
                            </button>
                            {!owner ? (
                              <button className="block w-full px-3 py-2 text-sm text-site-danger hover:bg-gray-50" onClick={() => setPending({ kind: 'remove', member: m })}>
                                Remove from clan
                              </button>
                            ) : null}
                            {isOwner && !owner ? (
                              <button className="block w-full px-3 py-2 text-sm hover:bg-gray-50" onClick={() => setPending({ kind: 'transfer', member: m })}>
                                Transfer ownership
                              </button>
                            ) : null}
                          </div>
                        ) : null}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
        {members.data ? <Pagination page={members.data.page} size={members.data.size} total={members.data.total} onPage={setPage} /> : null}
        <form
          className="mt-4 flex flex-wrap items-center gap-2 border-t border-site-border pt-4"
          onSubmit={(e) => {
            e.preventDefault();
            if (newMember.trim()) add.mutate(newMember.trim().replace(/^@/, ''), { onSuccess: () => setNewMember('') });
          }}
        >
          <span className="text-sm font-medium">Add member directly</span>
          <input className="input max-w-[14rem]" placeholder="username" value={newMember} onChange={(e) => setNewMember(e.target.value)} />
          <button className="btn" disabled={add.isPending || !newMember.trim()}>
            Add
          </button>
        </form>
      </div>
      <Confirm
        open={pending?.kind === 'remove'}
        title={`Remove ${pending?.member.displayName ?? ''}?`}
        message="They'll lose their roles and subteam place. Their past results are kept."
        danger
        confirmLabel="Remove"
        busy={remove.isPending}
        onClose={() => setPending(null)}
        onConfirm={() => pending && remove.mutate(pending.member.userId, { onSuccess: () => setPending(null) })}
      />
      <Confirm
        open={pending?.kind === 'transfer'}
        title={`Transfer ownership to ${pending?.member.displayName ?? ''}?`}
        message="You'll become an Admin. Only the new Owner (or the super admin) can transfer it back."
        danger
        confirmLabel="Transfer ownership"
        busy={transfer.isPending}
        onClose={() => setPending(null)}
        onConfirm={() => pending && transfer.mutate(pending.member.userId, { onSuccess: () => setPending(null) })}
      />
    </RequireClanManager>
  );
}
