import { useState } from 'react';
import { useRetireEntry, useSetRoster, useWithdrawEntry } from '../../api/hooks';
import type { Entry, Tournament, UserLite } from '../../api/types';
import { ClanCrest } from '../../components/ClanCrest';
import { StatusPill } from '../../components/badges';
import { ProblemMessage } from '../../components/ProblemMessage';
import { UserPicker } from '../../components/UserPicker';
import { Confirm, EmptyState, Modal } from '../../components/ui';

function RosterModal({ tournament, entry, onClose }: { tournament: Tournament; entry: Entry; onClose: () => void }) {
  const [roster, setRoster] = useState<UserLite[]>(entry.roster);
  const save = useSetRoster(tournament.id);
  const min = tournament.matchFormat.starters;
  const max = tournament.matchFormat.starters + tournament.matchFormat.subs;
  return (
    <Modal open onClose={onClose} title={`${entry.displayName} roster`}>
      <p className="mb-2 text-sm text-site-muted">
        Pick at least {min} players (starters) and up to {max} for starters and subs. A player can be on only one roster in this tournament.
      </p>
      <UserPicker value={roster} onChange={setRoster} candidates={entry.rosterCandidates ?? []} placeholder="Add player…" />
      <p className="hint">{roster.length} selected</p>
      <ProblemMessage error={save.error} className="mt-2" />
      <div className="mt-4 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button
          className="btn-clan"
          disabled={roster.length < min || save.isPending}
          onClick={() => save.mutate({ entryId: entry.id, roster: roster.map((u) => u.id) }, { onSuccess: onClose })}
        >
          Save roster
        </button>
      </div>
    </Modal>
  );
}

/** Host: an entry leaves mid-tournament. Its open matches are voided; results already played stand. */
function RetireModal({ tournament, entry, onClose }: { tournament: Tournament; entry: Entry; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const retire = useRetireEntry(tournament.id);
  return (
    <Modal open onClose={onClose} title={`Retire ${entry.displayName}?`}>
      <p className="mb-2 text-sm text-site-muted">
        Their remaining matches are voided. Results already played stand. In a knockout, their opponent goes through.
      </p>
      <textarea className="input h-20" maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Reason, e.g. left the clan" />
      <ProblemMessage error={retire.error} className="mt-2" />
      <div className="mt-3 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button
          className="btn-danger"
          disabled={reason.trim().length < 3 || retire.isPending}
          onClick={() => retire.mutate({ entryId: entry.id, reason: reason.trim() }, { onSuccess: onClose })}
        >
          Retire
        </button>
      </div>
    </Modal>
  );
}

export function EntriesTab({ tournament, entries }: { tournament: Tournament; entries: Entry[] }) {
  const [editing, setEditing] = useState<Entry | null>(null);
  const [withdrawing, setWithdrawing] = useState<Entry | null>(null);
  const withdraw = useWithdrawEntry(tournament.id);
  const [retiring, setRetiring] = useState<Entry | null>(null);
  const preLock = tournament.status === 'DRAFT' || tournament.status === 'REGISTRATION';
  if (entries.length === 0) return <EmptyState>No entries yet.</EmptyState>;
  return (
    <div className="space-y-2">
      <ProblemMessage error={withdraw.error} />
      {entries.map((e) => (
        <div key={e.id} className="rounded-xl border border-site-border bg-white p-3">
          <div className="flex flex-wrap items-center gap-2">
            <ClanCrest name={e.displayName} logoUrl={e.logoUrl} size={28} />
            <span className="flex-1 font-semibold">
              {e.seed ? <span className="mr-1 text-site-muted">[{e.seed}]</span> : null}
              {e.displayName}
              {e.groupId ? <span className="ml-2 text-xs text-site-muted">Group {e.groupId}</span> : null}
            </span>
            <StatusPill status={e.status} />
            {e.canManage && tournament.participantType !== 'PLAYER' && !e.rosterLocked ? (
              <button className="btn" onClick={() => setEditing(e)}>
                Edit roster
              </button>
            ) : null}
            {e.canManage && preLock && e.status !== 'WITHDRAWN' && e.status !== 'REJECTED' ? (
              <button className="btn" onClick={() => setWithdrawing(e)}>
                Withdraw
              </button>
            ) : null}
            {tournament.canManage && tournament.status === 'ONGOING' && e.status === 'ACCEPTED' ? (
              <button className="btn" onClick={() => setRetiring(e)}>
                Retire
              </button>
            ) : null}
          </div>
          {tournament.participantType !== 'PLAYER' ? (
            <p className="mt-1 text-sm text-site-muted">
              {e.roster.length ? e.roster.map((u) => u.displayName).join(', ') : 'Roster not set'}
              {e.rosterLocked ? ' · locked' : ''}
            </p>
          ) : null}
        </div>
      ))}
      {editing ? <RosterModal tournament={tournament} entry={editing} onClose={() => setEditing(null)} /> : null}
      {retiring ? <RetireModal tournament={tournament} entry={retiring} onClose={() => setRetiring(null)} /> : null}
      <Confirm
        open={!!withdrawing}
        title={`Withdraw ${withdrawing?.displayName ?? ''}?`}
        message="The entry is removed from this tournament."
        danger
        confirmLabel="Withdraw"
        busy={withdraw.isPending}
        onClose={() => setWithdrawing(null)}
        onConfirm={() => withdrawing && withdraw.mutate(withdrawing.id, { onSettled: () => setWithdrawing(null) })}
      />
    </div>
  );
}
