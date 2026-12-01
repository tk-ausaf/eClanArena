import { useState } from 'react';
import { useCreateSubteam, useDeleteSubteam, useMembers, useSetSubteamMembers, useSubteam, useSubteams, useUpdateSubteam } from '../../api/hooks';
import type { Subteam, UserLite } from '../../api/types';
import { ManageTabs, RequireClanManager, useClanContext } from '../../layouts/ClanLayout';
import { ProblemMessage } from '../../components/ProblemMessage';
import { UserPicker } from '../../components/UserPicker';
import { Confirm, EmptyState, Spinner } from '../../components/ui';

function useMemberCandidates(slug: string): { list: UserLite[]; subteamOf: Map<string, { slug: string; name: string }> } {
  const members = useMembers(slug, { size: 200, page: 0 });
  const list: UserLite[] = [];
  const subteamOf = new Map<string, { slug: string; name: string }>();
  for (const m of members.data?.items ?? []) {
    list.push({ id: m.userId, username: m.username, displayName: m.displayName, avatarUrl: m.avatarUrl, elo: m.elo, provisional: m.provisional });
    if (m.subteam) subteamOf.set(m.userId, { slug: m.subteam.slug, name: m.subteam.name });
  }
  return { list, subteamOf };
}

function Editor({ clanSlug, team, onDone }: { clanSlug: string; team: Subteam | null; onDone: () => void }) {
  const detail = useSubteam(clanSlug, team?.slug ?? '');
  const { list, subteamOf } = useMemberCandidates(clanSlug);
  const create = useCreateSubteam(clanSlug);
  const update = useUpdateSubteam(clanSlug);
  const setMembers = useSetSubteamMembers(clanSlug);
  const [name, setName] = useState(team?.name ?? '');
  const [captains, setCaptains] = useState<UserLite[]>(team?.captains ?? []);
  const [players, setPlayers] = useState<UserLite[] | null>(team ? null : []);
  const [confirmMove, setConfirmMove] = useState(false);

  // initialise player list once the detail loads
  if (team && players === null && detail.data) {
    setPlayers(detail.data.members.map((m) => ({ id: m.userId, username: m.username, displayName: m.displayName, avatarUrl: m.avatarUrl, elo: m.elo, provisional: m.provisional })));
  }
  const chosen = players ?? [];
  const moving = chosen.filter((p) => {
    const s = subteamOf.get(p.id);
    return s && s.slug !== team?.slug;
  });

  const busy = create.isPending || update.isPending || setMembers.isPending;
  const save = async () => {
    const memberIds = Array.from(new Set([...chosen.map((p) => p.id), ...captains.map((c) => c.id)]));
    if (team) {
      await update.mutateAsync({ team: team.slug, name: name.trim(), captainIds: captains.map((c) => c.id) });
      await setMembers.mutateAsync({ team: team.slug, memberIds });
    } else {
      await create.mutateAsync({ name: name.trim(), captainIds: captains.map((c) => c.id), memberIds });
    }
    onDone();
  };

  return (
    <div className="mt-4 rounded-xl border border-clan-200 bg-clan-50 p-4">
      <h3 className="section-title">{team ? `Edit ${team.name}` : 'New subteam'}</h3>
      {team && players === null ? <Spinner /> : (
        <div className="space-y-3">
          <label className="block">
            <span className="label">Name</span>
            <input className="input" value={name} maxLength={40} onChange={(e) => setName(e.target.value)} />
          </label>
          <div>
            <span className="label">Captains</span>
            <UserPicker value={captains} onChange={setCaptains} candidates={list} placeholder="Add captain…" />
          </div>
          <div>
            <span className="label">Players</span>
            <UserPicker value={chosen} onChange={setPlayers} candidates={list} placeholder="Add member…" />
          </div>
          <ProblemMessage error={create.error || update.error || setMembers.error} />
          <div className="flex justify-end gap-2">
            <button className="btn" onClick={onDone}>
              Cancel
            </button>
            <button
              className="btn-clan"
              disabled={busy || name.trim().length < 2}
              onClick={() => (moving.length ? setConfirmMove(true) : save().catch(() => undefined))}
            >
              Save
            </button>
          </div>
        </div>
      )}
      <Confirm
        open={confirmMove}
        title="Move players?"
        message={`${moving.map((p) => `${p.displayName} (${subteamOf.get(p.id)?.name})`).join(', ')} will move to this subteam.`}
        confirmLabel="Move and save"
        busy={busy}
        onClose={() => setConfirmMove(false)}
        onConfirm={() => {
          setConfirmMove(false);
          save().catch(() => undefined);
        }}
      />
    </div>
  );
}

export function ManageTeamsPage() {
  const clan = useClanContext();
  const subteams = useSubteams(clan.slug);
  const del = useDeleteSubteam(clan.slug);
  const [editing, setEditing] = useState<Subteam | 'new' | null>(null);
  const [deleting, setDeleting] = useState<Subteam | null>(null);

  return (
    <RequireClanManager clan={clan}>
      <ManageTabs clan={clan} />
      <div className="card">
        <div className="mb-2 flex items-center justify-between">
          <h2 className="section-title mb-0">Subteams</h2>
          <button className="btn-clan" onClick={() => setEditing('new')}>
            + New subteam
          </button>
        </div>
        <ProblemMessage error={del.error} className="mb-2" />
        {subteams.isPending ? (
          <Spinner />
        ) : (subteams.data ?? []).length === 0 ? (
          <EmptyState>No subteams yet.</EmptyState>
        ) : (
          <ul className="divide-y divide-site-border">
            {(subteams.data ?? []).map((s) => (
              <li key={s.id} className="flex flex-wrap items-center gap-3 py-2 text-sm">
                <span className="flex-1 font-semibold">{s.name}</span>
                <span className="text-site-muted">Captain {s.captains.map((c) => c.displayName).join(', ') || '-'}</span>
                <span className="w-20 text-right">{s.memberCount} players</span>
                <button className="btn" onClick={() => setEditing(s)}>
                  Edit
                </button>
                <button className="btn" onClick={() => setDeleting(s)}>
                  Delete
                </button>
              </li>
            ))}
          </ul>
        )}
        {editing ? (
          <Editor key={editing === 'new' ? 'new' : editing.id} clanSlug={clan.slug} team={editing === 'new' ? null : editing} onDone={() => setEditing(null)} />
        ) : null}
      </div>
      <Confirm
        open={!!deleting}
        title={`Delete ${deleting?.name ?? ''}?`}
        message="Players stay in the clan without a subteam. A subteam in an ongoing tournament can't be deleted."
        danger
        confirmLabel="Delete"
        busy={del.isPending}
        onClose={() => setDeleting(null)}
        onConfirm={() => deleting && del.mutate(deleting.slug, { onSettled: () => setDeleting(null) })}
      />
    </RequireClanManager>
  );
}
