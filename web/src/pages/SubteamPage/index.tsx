import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { isApiError } from '../../api/client';
import { useMembers, useSetSubteamMembers, useSubteam } from '../../api/hooks';
import type { UserLite } from '../../api/types';
import { useClanContext } from '../../layouts/ClanLayout';
import { StatusPill } from '../../components/badges';
import { NotFoundBlock, ProblemMessage } from '../../components/ProblemMessage';
import { UserPicker } from '../../components/UserPicker';
import { Modal, Spinner } from '../../components/ui';

export function SubteamPage() {
  const clan = useClanContext();
  const { team = '' } = useParams();
  const st = useSubteam(clan.slug, team);
  const [editing, setEditing] = useState(false);

  if (st.isPending) return <Spinner />;
  if (st.isError) return isApiError(st.error) && st.error.status === 404 ? <NotFoundBlock what="subteam" /> : <ProblemMessage error={st.error} />;
  const s = st.data;
  const captainIds = new Set(s.captains.map((c) => c.id));

  return (
    <div className="space-y-5">
      <section className="card">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-xl font-bold">{s.name}</h2>
          <span className="text-sm text-site-muted">Captain {s.captains.map((c) => c.displayName).join(', ') || '-'}</span>
        </div>
        <p className="mt-1 text-sm">
          Subteam record P {s.record.played} W {s.record.won} D {s.record.drawn} L {s.record.lost} · Avg Elo {s.avgElo !== null ? Math.round(s.avgElo) : '-'}
        </p>
      </section>
      <section className="card">
        <div className="mb-2 flex items-center justify-between">
          <h3 className="section-title mb-0">Roster</h3>
          {s.canManageRoster ? (
            <button className="btn-clan" onClick={() => setEditing(true)}>
              Manage roster
            </button>
          ) : null}
        </div>
        <div className="flex flex-wrap gap-2">
          {s.members.map((m) => (
            <Link key={m.userId} to={`/players/${m.username}`} className="rounded-full bg-clan-50 px-3 py-1 text-sm hover:underline">
              {m.displayName}
              {captainIds.has(m.userId) ? ' (C)' : ''} <span className="text-site-muted">{Math.round(m.elo)}</span>
            </Link>
          ))}
          {s.members.length === 0 ? <span className="text-sm text-site-muted">No players yet.</span> : null}
        </div>
      </section>
      <section className="card">
        <h3 className="section-title">Tournaments</h3>
        {s.tournaments.length === 0 ? (
          <p className="text-sm text-site-muted">Not entered in any tournaments.</p>
        ) : (
          <ul className="divide-y divide-site-border text-sm">
            {s.tournaments.map((t) => (
              <li key={t.id} className="flex items-center gap-3 py-2">
                <span className="flex-1 font-medium">{t.name}</span>
                <span className="text-site-muted">{t.standing}</span>
                <StatusPill status={t.status} />
                <Link to={`/${t.clanSlug}/tournaments/${t.slug}`} className="btn">
                  View
                </Link>
              </li>
            ))}
          </ul>
        )}
      </section>
      {editing ? (
        <RosterEditor
          clanSlug={clan.slug}
          team={s.slug}
          initial={s.members.map((m) => ({ id: m.userId, username: m.username, displayName: m.displayName, avatarUrl: m.avatarUrl, elo: m.elo, provisional: m.provisional }))}
          onClose={() => setEditing(false)}
        />
      ) : null}
    </div>
  );
}

function RosterEditor({ clanSlug, team, initial, onClose }: { clanSlug: string; team: string; initial: UserLite[]; onClose: () => void }) {
  const [players, setPlayers] = useState<UserLite[]>(initial);
  const members = useMembers(clanSlug, { size: 200, page: 0 });
  const save = useSetSubteamMembers(clanSlug);
  const candidates: UserLite[] = (members.data?.items ?? []).map((m) => ({
    id: m.userId, username: m.username, displayName: m.displayName, avatarUrl: m.avatarUrl, elo: m.elo, provisional: m.provisional,
  }));
  const moving = (members.data?.items ?? []).filter((m) => players.some((p) => p.id === m.userId) && m.subteam && m.subteam.slug !== team);

  return (
    <Modal open onClose={onClose} title="Manage roster">
      <UserPicker value={players} onChange={setPlayers} candidates={candidates} placeholder="Add a clan member…" />
      {moving.length > 0 ? (
        <p className="mt-2 rounded bg-amber-50 p-2 text-xs text-amber-900">
          {moving.map((m) => `${m.displayName} (${m.subteam?.name})`).join(', ')} will move from their current subteam.
        </p>
      ) : null}
      <ProblemMessage error={save.error} className="mt-2" />
      <div className="mt-4 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button className="btn-clan" disabled={save.isPending} onClick={() => save.mutate({ team, memberIds: players.map((p) => p.id) }, { onSuccess: onClose })}>
          Save
        </button>
      </div>
    </Modal>
  );
}

export { RosterEditor };
